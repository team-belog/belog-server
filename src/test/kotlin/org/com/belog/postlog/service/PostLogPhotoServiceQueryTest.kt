package org.com.belog.postlog.service

import org.com.belog.global.config.JpaAuditingConfig
import org.com.belog.global.error.BusinessException
import org.com.belog.global.storage.S3ObjectDeleter
import org.com.belog.global.storage.S3ObjectReadUrlProvider
import org.com.belog.group.code.GroupErrorCode
import org.com.belog.group.domain.Group
import org.com.belog.group.domain.GroupMember
import org.com.belog.group.domain.InviteCode
import org.com.belog.group.repository.GroupMemberRepository
import org.com.belog.group.repository.GroupRepository
import org.com.belog.group.service.GroupMemberFinder
import org.com.belog.meeting.code.MeetingErrorCode
import org.com.belog.meeting.domain.Meeting
import org.com.belog.meeting.domain.MeetingDateRange
import org.com.belog.meeting.repository.MeetingRepository
import org.com.belog.meeting.service.MeetingAccessChecker
import org.com.belog.postlog.code.PostLogErrorCode
import org.com.belog.postlog.domain.PostLogPhoto
import org.com.belog.postlog.domain.PostLogPhotoLike
import org.com.belog.postlog.domain.PostLogPhotoObjectKey
import org.com.belog.postlog.domain.PostLogTicket
import org.com.belog.postlog.infrastructure.S3PostLogPhotoObjectVerifier
import org.com.belog.postlog.infrastructure.S3PostLogPhotoUploadUrlProvider
import org.com.belog.postlog.repository.PostLogPhotoLikeRepository
import org.com.belog.postlog.repository.PostLogPhotoRepository
import org.com.belog.postlog.repository.PostLogTicketRepository
import org.com.belog.postlog.service.result.PostLogPhotoListItemResult
import org.com.belog.postlog.service.result.PostLogPhotoListResult
import org.com.belog.user.config.AccountNumberEncryptionConfig
import org.com.belog.user.domain.Bank
import org.com.belog.user.domain.BankAccount
import org.com.belog.user.domain.SocialProvider
import org.com.belog.user.domain.User
import org.com.belog.user.infrastructure.AccountNumberAttributeConverter
import org.com.belog.user.repository.UserRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager
import org.springframework.context.annotation.Import
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.Base64
import java.util.stream.Stream
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@DataJpaTest
@ActiveProfiles("test")
@Import(
    PostLogPhotoService::class,
    PostLogPhotoDeletionService::class,
    MeetingAccessChecker::class,
    JpaAuditingConfig::class,
    AccountNumberEncryptionConfig::class,
    AccountNumberAttributeConverter::class,
    GroupMemberFinder::class,
)
class PostLogPhotoServiceQueryTest {
    @Autowired
    private lateinit var photoService: PostLogPhotoService

    @Autowired
    private lateinit var entityManager: TestEntityManager

    @Autowired
    private lateinit var photoLikeRepository: PostLogPhotoLikeRepository

    @Autowired
    private lateinit var photoRepository: PostLogPhotoRepository

    @Autowired
    private lateinit var meetingRepository: MeetingRepository

    @Autowired
    private lateinit var groupMemberRepository: GroupMemberRepository

    @Autowired
    private lateinit var groupRepository: GroupRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @MockitoBean
    private lateinit var uploadUrlProvider: S3PostLogPhotoUploadUrlProvider

    @MockitoBean
    private lateinit var objectVerifier: S3PostLogPhotoObjectVerifier

    @MockitoBean
    private lateinit var registrationService: PostLogPhotoRegistrationService

    @MockitoBean
    private lateinit var objectReadUrlProvider: S3ObjectReadUrlProvider

    @MockitoBean
    private lateinit var objectDeleter: S3ObjectDeleter

    @Autowired
    private lateinit var ticketRepository: PostLogTicketRepository

    @BeforeEach
    fun setUpReadUrls() {
        `when`(objectReadUrlProvider.generateReadUrl(anyString())).thenAnswer { invocation ->
            "https://storage.example/${invocation.getArgument<String>(0)}"
        }
    }

    @Test
    fun `사진을 촬영 시각과 사진 ID 오름차순으로 조회한다`() {
        val context = saveMeetingContext()
        val latePhoto = savePhoto(context, "late.jpg", "2026-09-28T13:00:00+09:00")
        val firstPhoto = savePhoto(context, "first.jpg", "2026-09-28T12:00:00+09:00")
        val secondPhoto = savePhoto(context, "second.jpg", "2026-09-28T12:00:00+09:00")

        val result = photoService.getPhotos(context.meetingId, context.userId, cursor = null)

        assertEquals(
            listOf(requireNotNull(firstPhoto.id), requireNotNull(secondPhoto.id), requireNotNull(latePhoto.id)),
            result.photos().map { item -> item.photoId },
        )
    }

    @Test
    fun `사진을 촬영 현지 날짜 기준 만남 일차별로 묶어 조회한다`() {
        val context = saveMeetingContext()
        val beforeStartPhoto = savePhoto(context, "before-start.jpg", "2026-09-27T23:00:00+09:00")
        val firstDayPhoto = savePhoto(context, "first-day.jpg", "2026-09-28T00:30:00+09:00")
        val secondDayPhoto = savePhoto(context, "second-day.jpg", "2026-09-29T12:00:00+09:00")

        val result = photoService.getPhotos(context.meetingId, context.userId, cursor = null)

        assertEquals(listOf(-1, 1, 2), result.days.map { day -> day.dayNumber })
        assertEquals(
            listOf(LocalDate.of(2026, 9, 27), LocalDate.of(2026, 9, 28), LocalDate.of(2026, 9, 29)),
            result.days.map { day -> day.date },
        )
        assertEquals(
            listOf(beforeStartPhoto, firstDayPhoto, secondDayPhoto).map { photo -> listOf(requireNotNull(photo.id)) },
            result.days.map { day -> day.photos.map { item -> item.photoId } },
        )
    }

    @Test
    fun `UTC 촬영 순서와 현지 날짜 순서가 달라도 페이지를 넘어 일차 오름차순으로 조회한다`() {
        val context = saveMeetingContext()
        val laterLocalDatePhoto = savePhoto(context, "kiritimati.jpg", "2026-09-28T00:00:00+14:00")
        val earlierLocalDatePhoto = savePhoto(context, "baker-island.jpg", "2026-09-27T23:00:00-12:00")

        val firstPage = photoService.getPhotos(context.meetingId, context.userId, cursor = null, size = 1)
        val secondPage = photoService.getPhotos(context.meetingId, context.userId, cursor = firstPage.nextCursor, size = 1)

        assertEquals(listOf(-1, 1), listOf(firstPage, secondPage).flatMap { page -> page.days.map { day -> day.dayNumber } })
        assertEquals(
            listOf(requireNotNull(earlierLocalDatePhoto.id), requireNotNull(laterLocalDatePhoto.id)),
            listOf(firstPage, secondPage).flatMap { page -> page.photos().map { item -> item.photoId } },
        )
    }

    @Test
    fun `동일한 촬영 시각에서 페이지가 나뉘어도 사진을 누락하거나 중복하지 않는다`() {
        val context = saveMeetingContext()
        val photos =
            (1..5).map { sequence ->
                savePhoto(context, "same-time-$sequence.jpg", "2026-09-28T12:00:00+09:00")
            }

        val firstPage = photoService.getPhotos(context.meetingId, context.userId, cursor = null, size = 2)
        val secondPage = photoService.getPhotos(context.meetingId, context.userId, cursor = firstPage.nextCursor, size = 2)
        val thirdPage = photoService.getPhotos(context.meetingId, context.userId, cursor = secondPage.nextCursor, size = 2)
        val actualPhotoIds =
            listOf(firstPage, secondPage, thirdPage)
                .flatMap { page -> page.photos() }
                .map { item -> item.photoId }

        assertEquals(photos.map { photo -> requireNotNull(photo.id) }, actualPhotoIds)
        assertEquals(actualPhotoIds.size, actualPhotoIds.distinct().size)
        assertTrue(firstPage.hasNext)
        assertNotNull(firstPage.nextCursor)
        assertTrue(secondPage.hasNext)
        assertNotNull(secondPage.nextCursor)
        assertFalse(thirdPage.hasNext)
        assertNull(thirdPage.nextCursor)
    }

    @Test
    fun `사진 수가 조회 개수와 같으면 다음 페이지가 없다`() {
        val context = saveMeetingContext()
        savePhoto(context, "first.jpg", "2026-09-28T12:00:00+09:00")
        savePhoto(context, "second.jpg", "2026-09-28T13:00:00+09:00")

        val result = photoService.getPhotos(context.meetingId, context.userId, cursor = null, size = 2)

        assertEquals(2, result.photos().size)
        assertFalse(result.hasNext)
        assertNull(result.nextCursor)
    }

    @Test
    fun `등록된 사진이 없으면 빈 목록을 반환한다`() {
        val context = saveMeetingContext()

        val result = photoService.getPhotos(context.meetingId, context.userId, cursor = null)

        assertTrue(result.photos().isEmpty())
        assertFalse(result.hasNext)
        assertNull(result.nextCursor)
    }

    @Test
    fun `사진별 전체 좋아요 수와 로그인 사용자의 좋아요 여부를 반환한다`() {
        val context = saveMeetingContext()
        val otherMember = saveGroupMember(context.group, "other-member")
        val thirdMember = saveGroupMember(context.group, "third-member")
        val likedByMePhoto = savePhoto(context, "liked-by-me.jpg", "2026-09-28T12:00:00+09:00")
        val likedByOthersPhoto = savePhoto(context, "liked-by-others.jpg", "2026-09-28T13:00:00+09:00")
        val unlikedPhoto = savePhoto(context, "unliked.jpg", "2026-09-28T14:00:00+09:00")
        photoLikeRepository.saveAllAndFlush(
            listOf(
                PostLogPhotoLike.create(likedByMePhoto, context.groupMember),
                PostLogPhotoLike.create(likedByMePhoto, otherMember),
                PostLogPhotoLike.create(likedByMePhoto, thirdMember),
                PostLogPhotoLike.create(likedByOthersPhoto, otherMember),
            ),
        )

        val result = photoService.getPhotos(context.meetingId, context.userId, cursor = null)

        assertEquals(listOf(3L, 1L, 0L), result.photos().map { item -> item.likeCount })
        assertEquals(listOf(true, false, false), result.photos().map { item -> item.likedByMe })
        assertEquals(requireNotNull(unlikedPhoto.id), result.photos().last().photoId)
    }

    @Test
    fun `활성 그룹 멤버는 사진 상세와 본인의 좋아요 여부를 조회할 수 있다`() {
        val context = saveMeetingContext()
        val viewer = saveGroupMember(context.group, "viewer")
        val otherMember = saveGroupMember(context.group, "other-member")
        val capturedAt = "2026-09-28T12:30:00+05:30"
        val photo = savePhoto(context, "detail.jpg", capturedAt)
        val photoId = requireNotNull(photo.id)
        photoLikeRepository.saveAllAndFlush(
            listOf(
                PostLogPhotoLike.create(photo, viewer),
                PostLogPhotoLike.create(photo, otherMember),
            ),
        )
        entityManager.clear()

        val detail = photoService.getPhoto(photoId, requireNotNull(viewer.user.id))

        assertEquals(photoId, detail.photoId)
        assertEquals("https://storage.example/${photo.objectKey}", detail.photoUrl)
        assertEquals(OffsetDateTime.parse(capturedAt), detail.capturedAt)
        assertEquals(2L, detail.likeCount)
        assertTrue(detail.likedByMe)
        assertFalse(photoService.getPhoto(photoId, context.userId).likedByMe)
    }

    @Test
    fun `그룹 멤버가 아닌 사용자는 사진 상세를 조회할 수 없다`() {
        val context = saveMeetingContext()
        val photo = savePhoto(context, "detail.jpg", "2026-09-28T12:00:00+09:00")
        val outsider = saveCompletedUser("outsider")

        val exception =
            assertFailsWith<BusinessException> {
                photoService.getPhoto(requireNotNull(photo.id), requireNotNull(outsider.id))
            }

        assertEquals(GroupErrorCode.NOT_GROUP_MEMBER, exception.errorCode)
    }

    @Test
    fun `존재하지 않는 사진의 상세를 조회하면 사진 없음 오류를 반환한다`() {
        val context = saveMeetingContext()

        val exception =
            assertFailsWith<BusinessException> {
                photoService.getPhoto(Long.MAX_VALUE, context.userId)
            }

        assertEquals(PostLogErrorCode.POST_LOG_PHOTO_NOT_FOUND, exception.errorCode)
    }

    @Test
    fun `삭제된 만남의 사진 상세를 조회하면 사진 없음 오류를 반환한다`() {
        val context = saveMeetingContext()
        val photo = savePhoto(context, "detail.jpg", "2026-09-28T12:00:00+09:00")
        context.meeting.delete(Instant.parse("2026-09-29T00:00:00Z"))
        entityManager.flush()
        entityManager.clear()

        val exception =
            assertFailsWith<BusinessException> {
                photoService.getPhoto(requireNotNull(photo.id), context.userId)
            }

        assertEquals(PostLogErrorCode.POST_LOG_PHOTO_NOT_FOUND, exception.errorCode)
    }

    @Test
    fun `그룹 멤버가 아닌 사용자는 사진을 조회할 수 없다`() {
        val context = saveMeetingContext()
        val outsider = saveCompletedUser("outsider")

        val exception =
            assertFailsWith<BusinessException> {
                photoService.getPhotos(
                    meetingId = context.meetingId,
                    userId = requireNotNull(outsider.id),
                    cursor = null,
                )
            }

        assertEquals(GroupErrorCode.NOT_GROUP_MEMBER, exception.errorCode)
    }

    @Test
    fun `존재하지 않는 만남의 사진은 조회할 수 없다`() {
        val exception =
            assertFailsWith<BusinessException> {
                photoService.getPhotos(meetingId = Long.MAX_VALUE, userId = Long.MAX_VALUE, cursor = null)
            }

        assertEquals(MeetingErrorCode.MEETING_NOT_FOUND, exception.errorCode)
    }

    @Test
    fun `일정 조율 중인 만남의 사진은 조회할 수 없다`() {
        val context = saveMeetingContext()
        val meeting =
            meetingRepository.saveAndFlush(
                Meeting.createPoll(
                    group = context.group,
                    creator = context.groupMember,
                    name = "일정 조율 여행",
                    location = null,
                ),
            )

        val exception =
            assertFailsWith<BusinessException> {
                photoService.getPhotos(meetingId = requireNotNull(meeting.id), userId = context.userId, cursor = null)
            }

        assertEquals(PostLogErrorCode.MEETING_DATE_NOT_CONFIRMED, exception.errorCode)
    }

    @Test
    fun `업로더가 아닌 그룹 멤버도 사진을 삭제할 수 있고 좋아요도 함께 삭제된다`() {
        val context = saveMeetingContext()
        val otherMember = saveGroupMember(context.group, "other-member")
        val photo = savePhoto(context, "delete.jpg", "2026-09-28T12:00:00+09:00")
        val photoId = requireNotNull(photo.id)
        photoLikeRepository.saveAllAndFlush(
            listOf(
                PostLogPhotoLike.create(photo, context.groupMember),
                PostLogPhotoLike.create(photo, otherMember),
            ),
        )
        entityManager.clear()

        photoService.deletePhoto(photoId = photoId, userId = requireNotNull(otherMember.user.id))

        assertFalse(photoRepository.existsById(photoId))
        assertEquals(0L, photoLikeRepository.countByPhotoId(photoId))
        verify(objectDeleter).delete(photo.objectKey)
    }

    @Test
    fun `티켓 커버로 사용 중인 사진을 삭제하면 S3 객체는 유지한다`() {
        val context = saveMeetingContext()
        val photo = savePhoto(context, "cover.jpg", "2026-09-28T12:00:00+09:00")
        ticketRepository.saveAndFlush(
            PostLogTicket.issue(
                meeting = context.meeting,
                creator = context.groupMember,
                memory = "즐거웠던 여행",
                coverImageObjectKey = photo.objectKey,
                issuedAt = Instant.parse("2026-09-29T00:00:00Z"),
            ),
        )

        photoService.deletePhoto(photoId = requireNotNull(photo.id), userId = context.userId)

        assertFalse(photoRepository.existsById(requireNotNull(photo.id)))
        verify(objectDeleter, never()).delete(anyString())
    }

    @Test
    fun `그룹 멤버가 아닌 사용자는 사진을 삭제할 수 없다`() {
        val context = saveMeetingContext()
        val photo = savePhoto(context, "delete.jpg", "2026-09-28T12:00:00+09:00")
        val outsider = saveCompletedUser("outsider")

        val exception =
            assertFailsWith<BusinessException> {
                photoService.deletePhoto(photoId = requireNotNull(photo.id), userId = requireNotNull(outsider.id))
            }

        assertEquals(GroupErrorCode.NOT_GROUP_MEMBER, exception.errorCode)
    }

    @ParameterizedTest
    @MethodSource("invalidCursors")
    fun `올바르지 않은 사진 커서는 거부한다`(cursor: String) {
        val context = saveMeetingContext()

        val exception =
            assertFailsWith<BusinessException> {
                photoService.getPhotos(context.meetingId, context.userId, cursor)
            }

        assertEquals(PostLogErrorCode.INVALID_PHOTO_CURSOR, exception.errorCode)
    }

    private fun saveMeetingContext(): MeetingContext {
        val group =
            groupRepository.save(
                Group.create(
                    name = "주말 여행 모임",
                    coverImageObjectKey = null,
                    inviteCode = InviteCode.create("AB12CD"),
                ),
            )
        val groupMember = saveGroupMember(group, "member")
        val meeting =
            meetingRepository.saveAndFlush(
                Meeting.createFixed(
                    group = group,
                    creator = groupMember,
                    name = "광주 여행",
                    location = null,
                    dateRange = MeetingDateRange(LocalDate.of(2026, 9, 28), LocalDate.of(2026, 9, 28)),
                    confirmedAt = Instant.parse("2026-09-20T00:00:00Z"),
                    currentDate = LocalDate.of(2026, 9, 20),
                ),
            )
        return MeetingContext(
            group = group,
            groupMember = groupMember,
            meeting = meeting,
            meetingId = requireNotNull(meeting.id),
            userId = requireNotNull(groupMember.user.id),
        )
    }

    private fun savePhoto(
        context: MeetingContext,
        fileName: String,
        capturedAt: String,
    ): PostLogPhoto =
        photoRepository.saveAndFlush(
            PostLogPhoto.create(
                meeting = context.meeting,
                uploader = context.groupMember,
                objectKey =
                    PostLogPhotoObjectKey.create(
                        context.meetingId,
                        "post-logs/${context.meetingId}/photos/$fileName",
                    ),
                capturedAt = OffsetDateTime.parse(capturedAt),
            ),
        )

    private fun saveGroupMember(
        group: Group,
        userKey: String,
    ): GroupMember =
        groupMemberRepository.saveAndFlush(
            GroupMember.createMember(group, saveCompletedUser(userKey)),
        )

    private fun saveCompletedUser(userKey: String): User {
        val user =
            userRepository.save(
                User.createSocialUser(
                    email = "$userKey@example.com",
                    provider = SocialProvider.GOOGLE,
                    providerUserId = "$userKey-subject",
                ),
            )
        user.completeOnboarding(
            profileImageObjectKey = null,
            nickname = userKey.take(NICKNAME_MAX_LENGTH),
            lastName = "홍",
            firstName = userKey.take(NAME_MAX_LENGTH),
            bankAccount =
                BankAccount.create(
                    bank = Bank.KB_KOOKMIN,
                    accountNumber = "123456789012",
                ),
            completedAt = Instant.parse("2026-09-20T00:00:00Z"),
        )
        return userRepository.saveAndFlush(user)
    }

    private fun PostLogPhotoListResult.photos(): List<PostLogPhotoListItemResult> = days.flatMap { day -> day.photos }

    private data class MeetingContext(
        val group: Group,
        val groupMember: GroupMember,
        val meeting: Meeting,
        val meetingId: Long,
        val userId: Long,
    )

    companion object {
        private const val NICKNAME_MAX_LENGTH = 8
        private const val NAME_MAX_LENGTH = 10

        @JvmStatic
        fun invalidCursors(): Stream<String> =
            Stream.of(
                "not-base64!",
                encodeCursorValue("missing-delimiter"),
                encodeCursorValue("2026-09-28T03:00:00Z|1"),
                encodeCursorValue("not-a-date|2026-09-28T03:00:00Z|1"),
                encodeCursorValue("2026-09-28|not-an-instant|1"),
                encodeCursorValue("2026-09-28|2026-09-28T03:00:00Z|not-a-number"),
                encodeCursorValue("2026-09-28|2026-09-28T03:00:00Z|0"),
            )

        private fun encodeCursorValue(value: String): String =
            Base64
                .getUrlEncoder()
                .withoutPadding()
                .encodeToString(value.toByteArray(StandardCharsets.UTF_8))
    }
}
