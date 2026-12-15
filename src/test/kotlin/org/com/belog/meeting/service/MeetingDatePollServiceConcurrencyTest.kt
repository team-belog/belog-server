package org.com.belog.meeting.service

import org.com.belog.global.error.BusinessException
import org.com.belog.group.domain.Group
import org.com.belog.group.domain.GroupMember
import org.com.belog.group.domain.InviteCode
import org.com.belog.group.repository.GroupMemberRepository
import org.com.belog.group.repository.GroupRepository
import org.com.belog.meeting.code.MeetingErrorCode
import org.com.belog.meeting.domain.Meeting
import org.com.belog.meeting.domain.MeetingCandidateDateRange
import org.com.belog.meeting.domain.MeetingDateRange
import org.com.belog.meeting.domain.MeetingParticipant
import org.com.belog.meeting.domain.MeetingStatus
import org.com.belog.meeting.repository.MeetingAvailableDateRepository
import org.com.belog.meeting.repository.MeetingCandidateDateRangeRepository
import org.com.belog.meeting.repository.MeetingParticipantRepository
import org.com.belog.meeting.repository.MeetingRepository
import org.com.belog.meeting.repository.MeetingScheduleResponseRepository
import org.com.belog.notification.repository.NotificationOutboxRepository
import org.com.belog.notification.repository.NotificationRepository
import org.com.belog.user.domain.Bank
import org.com.belog.user.domain.BankAccount
import org.com.belog.user.domain.SocialProvider
import org.com.belog.user.domain.User
import org.com.belog.user.repository.UserRepository
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.annotation.Import
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.mysql.MySQLContainer
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@SpringBootTest
@ActiveProfiles("test")
@Import(MeetingDatePollServiceTest.FixedClockConfig::class)
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class MeetingDatePollServiceConcurrencyTest {
    @Autowired
    private lateinit var meetingDatePollService: MeetingDatePollService

    @Autowired
    private lateinit var meetingRepository: MeetingRepository

    @Autowired
    private lateinit var meetingParticipantRepository: MeetingParticipantRepository

    @Autowired
    private lateinit var meetingCandidateDateRangeRepository: MeetingCandidateDateRangeRepository

    @Autowired
    private lateinit var meetingScheduleResponseRepository: MeetingScheduleResponseRepository

    @Autowired
    private lateinit var meetingAvailableDateRepository: MeetingAvailableDateRepository

    @Autowired
    private lateinit var groupRepository: GroupRepository

    @Autowired
    private lateinit var groupMemberRepository: GroupMemberRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var notificationRepository: NotificationRepository

    @Autowired
    private lateinit var notificationOutboxRepository: NotificationOutboxRepository

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @AfterEach
    fun cleanUp() {
        notificationOutboxRepository.deleteAllInBatch()
        notificationRepository.deleteAllInBatch()
        meetingAvailableDateRepository.deleteAll()
        meetingScheduleResponseRepository.deleteAll()
        meetingCandidateDateRangeRepository.deleteAll()
        meetingParticipantRepository.deleteAll()
        meetingRepository.deleteAll()
        groupMemberRepository.deleteAll()
        groupRepository.deleteAll()
        userRepository.deleteAll()
    }

    @Test
    fun `같은 참여자의 동시 재제출은 응답 한 건과 한 요청의 선택만 남긴다`() {
        val (meetingId, _, memberId, firstId, secondId) = savePollContext()
        meetingDatePollService.respondDatePoll(meetingId, memberId, listOf(firstId, secondId))

        val results =
            runConcurrently(
                { meetingDatePollService.respondDatePoll(meetingId, memberId, listOf(firstId)) },
                { meetingDatePollService.respondDatePoll(meetingId, memberId, listOf(secondId)) },
            )

        assertEquals(listOf(null, null), results)
        assertEquals(1L, meetingScheduleResponseRepository.count())
        val selectedCandidateId =
            meetingAvailableDateRepository
                .findAllWithResponseParticipantAndCandidateByMeetingId(meetingId)
                .single()
                .candidateDateRange.id
        assertTrue(selectedCandidateId in setOf(firstId, secondId))
        assertEquals(1L, notificationRepository.count())
    }

    @Test
    fun `날짜 확정 트랜잭션과 겹친 재제출은 기존 투표를 변경하지 못한다`() {
        val (meetingId, creatorId, memberId, firstId, secondId) = savePollContext()
        meetingDatePollService.respondDatePoll(meetingId, memberId, listOf(firstId))
        val resultsBeforeConfirmation = meetingDatePollService.getDatePollResults(meetingId, memberId)
        val executor = Executors.newSingleThreadExecutor()
        val responseStarted = CountDownLatch(1)

        try {
            val response =
                requireNotNull(
                    TransactionTemplate(transactionManager).execute {
                        assertTrue(meetingDatePollService.confirmMeetingDate(meetingId, creatorId, firstId))
                        val pendingResponse =
                            executor.submit<BusinessException> {
                                responseStarted.countDown()
                                assertFailsWith<BusinessException> {
                                    meetingDatePollService.respondDatePoll(meetingId, memberId, listOf(secondId))
                                }
                            }
                        assertTrue(responseStarted.await(10, TimeUnit.SECONDS))
                        assertFailsWith<TimeoutException> { pendingResponse.get(1, TimeUnit.SECONDS) }
                        pendingResponse
                    },
                )

            assertEquals(MeetingErrorCode.DATE_POLL_NOT_SCHEDULING, response.get(10, TimeUnit.SECONDS).errorCode)
            assertEquals(MeetingStatus.CONFIRMED, meetingRepository.findById(meetingId).orElseThrow().status)
            assertEquals(resultsBeforeConfirmation, meetingDatePollService.getDatePollResults(meetingId, memberId))
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `후보 삭제와 해당 후보의 투표가 겹치면 삭제된 후보의 선택이 남지 않는다`() {
        val (meetingId, creatorId, memberId, removedId, _, replacement) = savePollContext()

        val (editError, voteError) =
            runConcurrently(
                { meetingDatePollService.editDatePollCandidates(meetingId, creatorId, replacement) },
                { meetingDatePollService.respondDatePoll(meetingId, memberId, listOf(removedId)) },
            )

        assertEquals(null, editError)
        assertEquals(false, meetingCandidateDateRangeRepository.existsById(removedId))
        assertEquals(0L, meetingAvailableDateRepository.count())
        if (voteError == null) {
            assertEquals(1L, meetingScheduleResponseRepository.count())
        } else {
            assertEquals(MeetingErrorCode.INVALID_AVAILABLE_DATE, voteError)
            assertEquals(0L, meetingScheduleResponseRepository.count())
        }
    }

    @Test
    fun `후보 삭제와 해당 후보의 확정이 겹치면 한 요청만 성공한다`() {
        val (meetingId, creatorId, _, removedId, _, replacement) = savePollContext()

        val (editError, confirmationError) =
            runConcurrently(
                { meetingDatePollService.editDatePollCandidates(meetingId, creatorId, replacement) },
                { meetingDatePollService.confirmMeetingDate(meetingId, creatorId, removedId) },
            )

        val meeting = meetingRepository.findById(meetingId).orElseThrow()
        if (editError == null) {
            assertEquals(MeetingErrorCode.INVALID_AVAILABLE_DATE, confirmationError)
            assertEquals(MeetingStatus.SCHEDULING, meeting.status)
            assertEquals(false, meetingCandidateDateRangeRepository.existsById(removedId))
        } else {
            assertEquals(MeetingErrorCode.DATE_POLL_CANDIDATES_NOT_EDITABLE, editError)
            assertEquals(null, confirmationError)
            assertEquals(MeetingStatus.CONFIRMED, meeting.status)
            assertEquals(true, meetingCandidateDateRangeRepository.existsById(removedId))
        }
    }

    private fun runConcurrently(vararg actions: () -> Unit): List<MeetingErrorCode?> {
        val executor = Executors.newFixedThreadPool(actions.size)
        val startSignal = CountDownLatch(1)
        try {
            val requests =
                actions.map { action ->
                    executor.submit<MeetingErrorCode?> {
                        startSignal.await()
                        try {
                            action()
                            null
                        } catch (exception: BusinessException) {
                            exception.errorCode as MeetingErrorCode
                        }
                    }
                }
            startSignal.countDown()
            return requests.map { request -> request.get(10, TimeUnit.SECONDS) }
        } finally {
            executor.shutdownNow()
        }
    }

    private fun savePollContext(): PollContext {
        val group = groupRepository.save(createGroup())
        val creator = saveGroupMember(group, "creator-subject", "생성자")
        val member = saveGroupMember(group, "member-subject", "참여자")
        val meeting = meetingRepository.saveAndFlush(createPollMeeting(group, creator))
        meetingParticipantRepository.saveAllAndFlush(listOf(creator, member).map { MeetingParticipant.create(meeting, it) })
        val removedDate = LocalDate.of(2026, 10, 1)
        val retainedDate = removedDate.plusDays(1)
        val addedDate = retainedDate.plusDays(1)
        val (removed, retained) =
            meetingCandidateDateRangeRepository.saveAllAndFlush(
                listOf(removedDate, retainedDate).map { date ->
                    MeetingCandidateDateRange.create(meeting, MeetingDateRange(date, date), removedDate)
                },
            )
        return PollContext(
            meetingId = requireNotNull(meeting.id),
            creatorId = requireNotNull(creator.user.id),
            memberId = requireNotNull(member.user.id),
            removedId = requireNotNull(removed.id),
            retainedId = requireNotNull(retained.id),
            replacement = listOf(MeetingDateRange(retainedDate, retainedDate), MeetingDateRange(addedDate, addedDate)),
        )
    }

    private data class PollContext(
        val meetingId: Long,
        val creatorId: Long,
        val memberId: Long,
        val removedId: Long,
        val retainedId: Long,
        val replacement: List<MeetingDateRange>,
    )

    private fun createGroup(): Group =
        Group.create(
            name = "주말 여행 모임",
            coverImageObjectKey = null,
            inviteCode = InviteCode.create("AB12CD"),
        )

    private fun createPollMeeting(
        group: Group,
        creator: GroupMember,
    ): Meeting =
        Meeting.createPoll(
            group = group,
            creator = creator,
            name = "광주 여행",
            location = null,
        )

    private fun saveGroupMember(
        group: Group,
        providerUserId: String,
        nickname: String,
    ): GroupMember {
        val user =
            userRepository.save(
                User.createSocialUser(
                    email = "$providerUserId@example.com",
                    provider = SocialProvider.GOOGLE,
                    providerUserId = providerUserId,
                ),
            )
        user.completeOnboarding(
            profileImageObjectKey = null,
            nickname = nickname,
            lastName = "홍",
            firstName = "길동",
            bankAccount =
                BankAccount.create(
                    bank = Bank.KB_KOOKMIN,
                    accountNumber = "123456789012",
                ),
            completedAt = Instant.parse("2026-09-15T00:00:00Z"),
        )
        userRepository.saveAndFlush(user)
        return groupMemberRepository.saveAndFlush(GroupMember.createMember(group, user))
    }

    companion object {
        @Container
        @ServiceConnection
        @JvmField
        val mysql = MySQLContainer("mysql:8.4")
    }
}
