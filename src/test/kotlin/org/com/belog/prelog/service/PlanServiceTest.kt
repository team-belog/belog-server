package org.com.belog.prelog.service

import org.com.belog.global.error.BusinessException
import org.com.belog.group.code.GroupErrorCode
import org.com.belog.group.domain.Group
import org.com.belog.group.domain.GroupMember
import org.com.belog.group.domain.GroupRole
import org.com.belog.group.repository.GroupMemberRepository
import org.com.belog.group.service.GroupMemberFinder
import org.com.belog.meeting.code.MeetingErrorCode
import org.com.belog.meeting.domain.Meeting
import org.com.belog.meeting.domain.MeetingParticipant
import org.com.belog.meeting.repository.MeetingParticipantRepository
import org.com.belog.meeting.repository.MeetingRepository
import org.com.belog.meeting.service.MeetingAccessChecker
import org.com.belog.notification.domain.NotificationType
import org.com.belog.notification.service.NotificationService
import org.com.belog.notification.service.command.CreateNotificationCommand
import org.com.belog.prelog.code.PreLogErrorCode
import org.com.belog.prelog.domain.LocationResolutionStatus
import org.com.belog.prelog.domain.MapProvider
import org.com.belog.prelog.domain.Plan
import org.com.belog.prelog.domain.PlanCategory
import org.com.belog.prelog.domain.PlanLocation
import org.com.belog.prelog.domain.PlanType
import org.com.belog.prelog.infrastructure.PlanLocationResolver
import org.com.belog.prelog.infrastructure.kakao.KakaoMapUrlDetector
import org.com.belog.prelog.repository.PlanLikeRepository
import org.com.belog.prelog.repository.PlanRepository
import org.com.belog.prelog.service.result.PlanLocationResolution
import org.com.belog.user.domain.User
import org.com.belog.user.service.UserService
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mockito.any
import org.mockito.Mockito.inOrder
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import org.springframework.data.domain.PageRequest
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionStatus
import org.springframework.transaction.support.SimpleTransactionStatus
import java.math.BigDecimal
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PlanServiceTest {
    private val meetingRepository = mock(MeetingRepository::class.java)
    private val groupMemberRepository = mock(GroupMemberRepository::class.java)
    private val planRepository = mock(PlanRepository::class.java)
    private val planLikeRepository = mock(PlanLikeRepository::class.java)
    private val meetingParticipantRepository = mock(MeetingParticipantRepository::class.java)
    private val notificationService = mock(NotificationService::class.java)
    private val userService = mock(UserService::class.java)
    private val groupMemberFinder = GroupMemberFinder(groupMemberRepository)
    private val planService =
        PlanService(
            meetingRepository,
            planRepository,
            planLikeRepository,
            meetingParticipantRepository,
            MeetingAccessChecker(groupMemberFinder, meetingParticipantRepository),
            groupMemberFinder,
            notificationService,
            userService,
        )

    private val locationResolver = mock(PlanLocationResolver::class.java)
    private val transactionManager =
        mock(PlatformTransactionManager::class.java).also { manager ->
            `when`(manager.getTransaction(any())).thenAnswer { SimpleTransactionStatus() }
        }
    private val planUpdateService =
        PlanUpdateService(
            planRepository,
            groupMemberFinder,
            PlanLocationService(planService, PlanMapUrlDetector(listOf(KakaoMapUrlDetector())), listOf(locationResolver)),
            transactionManager,
        )

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `그룹 멤버가 메모 상세를 조회하면 작성자 여부에 따른 수정 권한을 반환한다`(isCreator: Boolean) {
        val target = stubPlanActionTarget(loginIsPlanCreator = isCreator, type = PlanType.MEMO)

        val result = planService.getPlanDetail(planId = 20L, userId = 15L)

        assertEquals(20L, result.planId)
        assertEquals(PlanType.MEMO, result.type)
        assertNull(result.url)
        assertEquals(target.plan.category, result.category)
        assertEquals(target.plan.title, result.title)
        assertEquals(target.plan.content, result.content)
        assertEquals(isCreator, result.canEdit)
    }

    @Test
    fun `존재하지 않는 계획은 상세 조회할 수 없다`() {
        val exception =
            assertFailsWith<BusinessException> {
                planService.getPlanDetail(planId = 20L, userId = 15L)
            }

        assertEquals(PreLogErrorCode.PLAN_NOT_FOUND, exception.errorCode)
    }

    @Test
    fun `활성 그룹 멤버가 아니면 메모 상세를 조회할 수 없다`() {
        stubPlanActionTarget(loginIsPlanCreator = true, type = PlanType.MEMO)
        `when`(groupMemberRepository.findByGroupIdAndUserIdAndWithdrawnAtIsNull(3L, 15L)).thenReturn(null)

        val exception =
            assertFailsWith<BusinessException> {
                planService.getPlanDetail(planId = 20L, userId = 15L)
            }

        assertEquals(GroupErrorCode.NOT_GROUP_MEMBER, exception.errorCode)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `위치 계획 상세는 링크와 작성자 여부에 따른 수정 권한을 반환한다`(isCreator: Boolean) {
        stubPlanActionTarget(loginIsPlanCreator = isCreator, locationUrl = KAKAO_MAP_URL)

        val result = planService.getPlanDetail(planId = 20L, userId = 15L)

        assertEquals(PlanType.LOCATION, result.type)
        assertEquals(KAKAO_MAP_URL, result.url)
        assertNull(result.content)
        assertEquals(isCreator, result.canEdit)
    }

    @Test
    fun `그룹 멤버만 계획 목록을 조회할 수 있다`() {
        val context = meetingContext()
        `when`(meetingRepository.findActiveById(1L)).thenReturn(context.meeting)
        `when`(groupMemberRepository.findByGroupIdAndUserIdAndWithdrawnAtIsNull(3L, 15L)).thenReturn(null)

        val exception =
            assertFailsWith<BusinessException> {
                planService.getPlans(
                    meetingId = 1L,
                    userId = 15L,
                    category = null,
                    pinnedOnly = false,
                    cursor = null,
                )
            }

        assertEquals(GroupErrorCode.NOT_GROUP_MEMBER, exception.errorCode)
        verifyNoInteractions(planRepository)
    }

    @Test
    fun `계획 목록이 비어 있으면 좋아요를 조회하지 않는다`() {
        stubPlanList(loginGroupMemberId = 10L, planCreatorId = 11L, isMeetingCreator = false)
        `when`(
            planRepository.findPageWithCreator(
                meetingId = 1L,
                category = null,
                pinnedOnly = false,
                cursorPinned = null,
                cursorId = null,
                pageable = PageRequest.of(0, 21),
            ),
        ).thenReturn(emptyList())

        val result = getPlans()

        assertTrue(result.items.isEmpty())
        assertFalse(result.hasNext)
        assertNull(result.nextCursor)
        verifyNoInteractions(planLikeRepository)
    }

    @Test
    fun `계획 작성자는 종료된 만남에서도 자신의 계획을 삭제할 수 있다`() {
        stubPlanList(
            loginGroupMemberId = 10L,
            planCreatorId = 10L,
            isMeetingCreator = false,
            address = "광주광역시 동구",
            ended = true,
        )

        val result = getPlans()

        assertTrue(result.items.single().canDelete)
        assertEquals("광주광역시 동구", result.items.single().content)
    }

    @Test
    fun `만남 생성자는 다른 사용자의 계획을 삭제할 수 있다`() {
        val memoContent = "가".repeat(Plan.CONTENT_MAX_LENGTH)
        stubPlanList(
            loginGroupMemberId = 10L,
            planCreatorId = 11L,
            isMeetingCreator = true,
            type = PlanType.MEMO,
            content = memoContent,
        )

        val result = getPlans()

        assertTrue(result.items.single().canDelete)
        assertEquals(memoContent, result.items.single().content)
    }

    @Test
    fun `만남 생성자가 아닌 그룹 생성자는 다른 사용자의 계획을 삭제할 수 없다`() {
        stubPlanList(
            loginGroupMemberId = 10L,
            planCreatorId = 11L,
            isMeetingCreator = false,
            loginRole = GroupRole.OWNER,
        )

        val result = getPlans()

        assertFalse(result.items.single().canDelete)
        assertNull(result.items.single().content)
    }

    @Test
    fun `메모 작성자는 자신의 메모를 수정할 수 있다`() {
        val target = stubPlanActionTarget(loginIsPlanCreator = true, type = PlanType.MEMO)

        val result =
            planUpdateService.updatePlan(
                planId = 20L,
                userId = 15L,
                category = PlanCategory.CAFE,
                title = "수정한 메모",
                url = null,
                content = "변경한 내용",
            )

        assertSame(target.plan, result)
        assertEquals(PlanType.MEMO, result.type)
        assertEquals(PlanCategory.CAFE, result.category)
        assertEquals("수정한 메모", result.title)
        assertEquals("변경한 내용", result.content)
    }

    @Test
    fun `저장된 위치 계획에 메모 본문을 제출하면 수정할 수 없다`() {
        val target = stubPlanActionTarget(loginIsPlanCreator = true)

        val exception =
            assertFailsWith<BusinessException> {
                planUpdateService.updatePlan(
                    planId = 20L,
                    userId = 15L,
                    category = PlanCategory.OTHER,
                    title = "수정 시도",
                    url = null,
                    content = "변경 시도",
                )
            }

        assertEquals(PreLogErrorCode.PLAN_UPDATE_TYPE_MISMATCH, exception.errorCode)
        assertEquals(PlanType.LOCATION, target.plan.type)
        assertEquals(PlanCategory.RESTAURANT, target.plan.category)
        assertEquals("맛집", target.plan.title)
        assertEquals("https://example.com/place", target.plan.url)
        assertNull(target.plan.content)
    }

    @Test
    fun `계획 작성자가 아니면 계획을 수정할 수 없다`() {
        val target = stubPlanActionTarget(loginIsPlanCreator = false, type = PlanType.MEMO)

        val exception =
            assertFailsWith<BusinessException> {
                planUpdateService.updatePlan(
                    planId = 20L,
                    userId = 15L,
                    category = PlanCategory.OTHER,
                    title = "수정 시도",
                    url = null,
                    content = "수정할 수 없는 내용",
                )
            }

        assertEquals(PreLogErrorCode.PLAN_UPDATE_FORBIDDEN, exception.errorCode)
        assertEquals(PlanType.MEMO, target.plan.type)
        assertEquals("준비물", target.plan.title)
        assertEquals("가".repeat(Plan.CONTENT_MAX_LENGTH), target.plan.content)
    }

    @Test
    fun `종료된 만남에서도 작성자는 같은 지도 URL의 위치와 고정을 유지하며 계획을 수정한다`() {
        val plan = stubLocationUpdate(locationUrl = KAKAO_MAP_URL)
        `when`(plan.meeting.isEnded()).thenReturn(true)
        val location = resolvedLocation(MapProvider.KAKAO)
        plan.resolveLocation(location)
        plan.pin()

        assertSame(plan, updateLocationPlan(" $KAKAO_MAP_URL "))

        assertEquals(PlanCategory.CAFE, plan.category)
        assertEquals("새로운 장소", plan.title)
        assertEquals(KAKAO_MAP_URL, plan.url)
        assertEquals(LocationResolutionStatus.RESOLVED, plan.locationStatus)
        assertSame(location, plan.location)
        assertTrue(plan.pinned)
        verifyNoInteractions(locationResolver)
    }

    @Test
    fun `위치 추출에 실패한 계획을 같은 URL로 저장하면 위치를 다시 추출한다`() {
        val plan = stubLocationUpdate(locationUrl = KAKAO_MAP_URL)
        plan.failLocationResolution(MapProvider.KAKAO)
        val location = resolvedLocation(MapProvider.KAKAO)
        `when`(locationResolver.provider).thenReturn(MapProvider.KAKAO)
        `when`(locationResolver.resolve(KAKAO_MAP_URL)).thenReturn(PlanLocationResolution.Resolved(location))

        assertSame(plan, updateLocationPlan(" $KAKAO_MAP_URL "))

        assertEquals(KAKAO_MAP_URL, plan.url)
        assertEquals("새로운 장소", plan.title)
        assertEquals(LocationResolutionStatus.RESOLVED, plan.locationStatus)
        assertSame(location, plan.location)
    }

    @Test
    fun `새 지도 URL을 추출해 링크와 위치를 함께 변경한다`() {
        val plan = stubLocationUpdate()
        plan.resolveLocation(resolvedLocation())
        val newLocation = resolvedLocation(MapProvider.KAKAO)
        `when`(locationResolver.provider).thenReturn(MapProvider.KAKAO)
        `when`(locationResolver.resolve(KAKAO_MAP_URL)).thenReturn(PlanLocationResolution.Resolved(newLocation))

        assertSame(plan, updateLocationPlan(KAKAO_MAP_URL))

        assertEquals(KAKAO_MAP_URL, plan.url)
        assertEquals(LocationResolutionStatus.RESOLVED, plan.locationStatus)
        assertSame(newLocation, plan.location)
        val order = inOrder(transactionManager, locationResolver)
        order.verify(transactionManager).commit(any(TransactionStatus::class.java))
        order.verify(locationResolver).resolve(KAKAO_MAP_URL)
        order.verify(transactionManager).commit(any(TransactionStatus::class.java))
    }

    @Test
    fun `다른 요청이 같은 URL의 위치 추출 실패를 먼저 저장하면 늦은 성공을 반영한다`() {
        val plan = stubLocationUpdate()
        val location = resolvedLocation(MapProvider.KAKAO)
        `when`(locationResolver.provider).thenReturn(MapProvider.KAKAO)
        `when`(locationResolver.resolve(KAKAO_MAP_URL)).thenAnswer {
            plan.updateLocation(PlanCategory.CAFE, "다른 요청의 제목", KAKAO_MAP_URL)
            plan.failLocationResolution(MapProvider.KAKAO)
            PlanLocationResolution.Resolved(location)
        }

        updateLocationPlan(KAKAO_MAP_URL)

        assertEquals(KAKAO_MAP_URL, plan.url)
        assertEquals(LocationResolutionStatus.RESOLVED, plan.locationStatus)
        assertSame(location, plan.location)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `다른 요청이 같은 URL의 좌표를 먼저 저장하면 늦게 도착한 결과와 관계없이 좌표를 유지한다`(lateResultSucceeded: Boolean) {
        val plan = stubLocationUpdate()
        val storedLocation = resolvedLocation(MapProvider.KAKAO)
        val lateResult =
            if (lateResultSucceeded) {
                PlanLocationResolution.Resolved(resolvedLocation(MapProvider.KAKAO, latitude = "37.50"))
            } else {
                PlanLocationResolution.ProviderFailed(MapProvider.KAKAO)
            }
        `when`(locationResolver.provider).thenReturn(MapProvider.KAKAO)
        `when`(locationResolver.resolve(KAKAO_MAP_URL)).thenAnswer {
            plan.updateLocation(PlanCategory.CAFE, "다른 요청의 제목", KAKAO_MAP_URL)
            plan.resolveLocation(storedLocation)
            lateResult
        }

        updateLocationPlan(KAKAO_MAP_URL)

        assertEquals(LocationResolutionStatus.RESOLVED, plan.locationStatus)
        assertSame(storedLocation, plan.location)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `새 URL에 좌표가 없으면 이전 링크의 위치를 제거한다`(providerFailed: Boolean) {
        val plan = stubLocationUpdate()
        plan.resolveLocation(resolvedLocation())
        val url = if (providerFailed) KAKAO_MAP_URL else "https://example.com/new"
        if (providerFailed) {
            `when`(locationResolver.provider).thenReturn(MapProvider.KAKAO)
            `when`(locationResolver.resolve(url)).thenReturn(PlanLocationResolution.ProviderFailed(MapProvider.KAKAO))
        }

        updateLocationPlan(url)

        assertEquals(url, plan.url)
        if (providerFailed) {
            assertEquals(LocationResolutionStatus.FAILED, plan.locationStatus)
            val location = requireNotNull(plan.location)
            assertEquals(MapProvider.KAKAO, location.provider)
            assertNull(location.latitude)
            assertNull(location.longitude)
            assertNull(location.address)
        } else {
            assertEquals(LocationResolutionStatus.NOT_APPLICABLE, plan.locationStatus)
            assertNull(plan.location)
            verifyNoInteractions(locationResolver)
        }
    }

    @Test
    fun `위치 작성자가 아니면 외부 조회 없이 수정을 거절한다`() {
        val plan = stubLocationUpdate(loginIsPlanCreator = false)

        val exception = assertFailsWith<BusinessException> { updateLocationPlan(KAKAO_MAP_URL) }

        assertEquals(PreLogErrorCode.PLAN_UPDATE_FORBIDDEN, exception.errorCode)
        assertEquals("https://example.com/place", plan.url)
        verifyNoInteractions(locationResolver)
    }

    @Test
    fun `저장된 메모에 링크를 제출하면 외부 조회 없이 거절한다`() {
        val plan = stubPlanActionTarget(loginIsPlanCreator = true, type = PlanType.MEMO).plan

        val exception = assertFailsWith<BusinessException> { updateLocationPlan(KAKAO_MAP_URL) }

        assertEquals(PreLogErrorCode.PLAN_UPDATE_TYPE_MISMATCH, exception.errorCode)
        assertNull(plan.url)
        verifyNoInteractions(locationResolver)
    }

    @Test
    fun `잘못된 URL을 거절하고 기존 위치를 유지한다`() {
        val plan = stubLocationUpdate()
        val location = resolvedLocation()
        plan.resolveLocation(location)

        val exception = assertFailsWith<BusinessException> { updateLocationPlan("ftp://example.com") }

        assertEquals(PreLogErrorCode.INVALID_PLAN, exception.errorCode)
        assertEquals("https://example.com/place", plan.url)
        assertEquals("맛집", plan.title)
        assertSame(location, plan.location)
    }

    @Test
    fun `서비스에서 계획 작성자는 자신의 계획을 삭제할 수 있다`() {
        val target = stubPlanActionTarget(loginIsPlanCreator = true)

        planService.deletePlan(planId = 20L, userId = 15L)

        verify(planLikeRepository).deleteAllByPlanId(20L)
        verify(planRepository).delete(target.plan)
    }

    @Test
    fun `서비스에서 만남 생성자는 다른 사용자의 계획을 삭제할 수 있다`() {
        val target = stubPlanActionTarget(loginIsPlanCreator = false, loginIsMeetingCreator = true)

        planService.deletePlan(planId = 20L, userId = 15L)

        verify(planLikeRepository).deleteAllByPlanId(20L)
        verify(planRepository).delete(target.plan)
    }

    @Test
    fun `작성자와 만남 생성자가 아니면 계획을 삭제할 수 없다`() {
        val target = stubPlanActionTarget(loginIsPlanCreator = false, loginIsMeetingCreator = false)

        val exception =
            assertFailsWith<BusinessException> {
                planService.deletePlan(planId = 20L, userId = 15L)
            }

        assertEquals(PreLogErrorCode.PLAN_DELETE_FORBIDDEN, exception.errorCode)
        verifyNoInteractions(planLikeRepository)
        verify(planRepository, never()).delete(target.plan)
    }

    @Test
    fun `존재하지 않는 계획은 수정하거나 삭제할 수 없다`() {
        `when`(planRepository.findByIdWithMeetingAndCreator(20L)).thenReturn(null)

        val updateException =
            assertFailsWith<BusinessException> {
                planUpdateService.updatePlan(
                    planId = 20L,
                    userId = 15L,
                    category = PlanCategory.CAFE,
                    title = "카페",
                    url = null,
                    content = "내용",
                )
            }
        val deleteException =
            assertFailsWith<BusinessException> {
                planService.deletePlan(planId = 20L, userId = 15L)
            }

        assertEquals(PreLogErrorCode.PLAN_NOT_FOUND, updateException.errorCode)
        assertEquals(PreLogErrorCode.PLAN_NOT_FOUND, deleteException.errorCode)
        verifyNoInteractions(planLikeRepository)
    }

    @Test
    fun `일반 그룹 멤버는 다른 사용자의 계획을 핀 고정할 수 있다`() {
        val plan = stubPlanPinTarget()

        planService.pinPlan(planId = 20L, userId = 15L)

        assertTrue(plan.pinned)
    }

    @Test
    fun `일반 그룹 멤버는 다른 사용자가 고정한 계획을 해제할 수 있다`() {
        val plan = stubPlanPinTarget(initiallyPinned = true)

        planService.unpinPlan(planId = 20L, userId = 15L)

        assertFalse(plan.pinned)
    }

    @Test
    fun `그룹 멤버가 아니면 계획을 핀 고정하거나 해제할 수 없다`() {
        val context = meetingContext()
        val plan = mock(Plan::class.java)
        `when`(plan.meeting).thenReturn(context.meeting)
        `when`(planRepository.findActiveByIdForUpdate(20L)).thenReturn(plan)
        `when`(groupMemberRepository.findByGroupIdAndUserIdAndWithdrawnAtIsNull(3L, 15L)).thenReturn(null)

        val pinException =
            assertFailsWith<BusinessException> {
                planService.pinPlan(planId = 20L, userId = 15L)
            }
        val unpinException =
            assertFailsWith<BusinessException> {
                planService.unpinPlan(planId = 20L, userId = 15L)
            }

        assertEquals(GroupErrorCode.NOT_GROUP_MEMBER, pinException.errorCode)
        assertEquals(GroupErrorCode.NOT_GROUP_MEMBER, unpinException.errorCode)
        verifyNoInteractions(planLikeRepository)
    }

    @Test
    fun `존재하지 않는 만남에는 계획을 생성할 수 없다`() {
        `when`(meetingRepository.findActiveById(1L)).thenReturn(null)

        val exception =
            assertFailsWith<BusinessException> {
                planService.createLocationPlan(
                    meetingId = 1L,
                    creatorUserId = 15L,
                    category = PlanCategory.RESTAURANT,
                    title = "맛집",
                    url = "https://example.com/place",
                )
            }

        assertEquals(MeetingErrorCode.MEETING_NOT_FOUND, exception.errorCode)
        verifyNoInteractions(planRepository)
    }

    @Test
    fun `해당 만남이 속한 그룹의 멤버가 아니면 계획을 생성할 수 없다`() {
        val context = meetingContext()
        `when`(meetingRepository.findActiveById(1L)).thenReturn(context.meeting)
        `when`(groupMemberRepository.findByGroupIdAndUserIdAndWithdrawnAtIsNull(3L, 15L)).thenReturn(null)

        val exception =
            assertFailsWith<BusinessException> {
                planService.createMemoPlan(
                    meetingId = 1L,
                    creatorUserId = 15L,
                    category = PlanCategory.OTHER,
                    title = "메모",
                    content = "내용",
                )
            }

        assertEquals(GroupErrorCode.NOT_GROUP_MEMBER, exception.errorCode)
        verifyNoInteractions(planRepository)
    }

    @Test
    fun `만남 참여자가 아닌 그룹 멤버는 계획을 생성할 수 없다`() {
        val context = meetingContext()
        stubPlanCreator(context, participating = false)

        val exception =
            assertFailsWith<BusinessException> {
                planService.createMemoPlan(
                    meetingId = 1L,
                    creatorUserId = 15L,
                    category = PlanCategory.OTHER,
                    title = "메모",
                    content = "내용",
                )
            }

        assertEquals(MeetingErrorCode.NOT_MEETING_PARTICIPANT, exception.errorCode)
        verifyNoInteractions(planRepository)
        verifyNoInteractions(notificationService)
    }

    @Test
    fun `계획을 등록하면 등록자를 제외한 만남 참여자에게 등록 알림을 저장한다`() {
        val context = meetingContext()
        stubPlanCreator(context)
        val participants = listOf(15L, 16L, 17L).map { userId -> meetingParticipant(userId) }
        `when`(meetingParticipantRepository.findAllActiveWithUserByMeetingId(1L)).thenReturn(participants)

        planService.createLocationPlan(
            meetingId = 1L,
            creatorUserId = 15L,
            category = PlanCategory.CAFE,
            title = "카페",
            url = "https://example.com/cafe",
        )

        assertEquals(
            listOf(16L, 17L).map { recipientUserId ->
                CreateNotificationCommand(
                    recipientUserId = recipientUserId,
                    actorUserId = 15L,
                    type = NotificationType.PRE_LOG_PLAN_CREATED,
                    message = "등록자 님이 새로운 계획을 등록했어요",
                    targetId = 1L,
                    deduplicationKey = "PRE_LOG_PLAN_CREATED:20:$recipientUserId",
                )
            },
            requestedNotificationCommands(),
        )
    }

    @Test
    fun `종료된 만남에는 계획을 생성할 수 없다`() {
        val context = meetingContext(ended = true)
        val groupMember = mock(GroupMember::class.java)
        `when`(groupMember.id).thenReturn(CREATOR_GROUP_MEMBER_ID)
        `when`(meetingRepository.findActiveById(1L)).thenReturn(context.meeting)
        `when`(groupMemberRepository.findByGroupIdAndUserIdAndWithdrawnAtIsNull(3L, 15L)).thenReturn(groupMember)
        `when`(meetingParticipantRepository.existsByMeetingIdAndGroupMemberId(1L, CREATOR_GROUP_MEMBER_ID)).thenReturn(true)

        val exception =
            assertFailsWith<BusinessException> {
                planService.createLocationPlan(
                    meetingId = 1L,
                    creatorUserId = 15L,
                    category = PlanCategory.CAFE,
                    title = "카페",
                    url = "https://example.com/cafe",
                )
            }

        assertEquals(PreLogErrorCode.MEETING_ALREADY_ENDED, exception.errorCode)
        verifyNoInteractions(planRepository)
        verifyNoInteractions(notificationService)
    }

    private fun meetingContext(ended: Boolean = false): MeetingContext {
        val group = mock(Group::class.java)
        val meeting = mock(Meeting::class.java)
        `when`(group.id).thenReturn(3L)
        `when`(meeting.id).thenReturn(1L)
        `when`(meeting.group).thenReturn(group)
        `when`(meeting.isEnded()).thenReturn(ended)
        return MeetingContext(group, meeting)
    }

    private fun stubPlanCreator(
        context: MeetingContext,
        participating: Boolean = true,
    ): GroupMember {
        val creatorUser = mock(User::class.java)
        val creator = mock(GroupMember::class.java)
        `when`(creatorUser.id).thenReturn(15L)
        `when`(creator.id).thenReturn(CREATOR_GROUP_MEMBER_ID)
        `when`(creator.user).thenReturn(creatorUser)
        `when`(creator.group).thenReturn(context.group)
        `when`(creator.belongsTo(context.group)).thenCallRealMethod()
        `when`(userService.resolveDisplayNickname(creatorUser)).thenReturn("등록자")
        `when`(meetingRepository.findActiveById(1L)).thenReturn(context.meeting)
        `when`(groupMemberRepository.findByGroupIdAndUserIdAndWithdrawnAtIsNull(3L, 15L)).thenReturn(creator)
        `when`(meetingParticipantRepository.existsByMeetingIdAndGroupMemberId(1L, CREATOR_GROUP_MEMBER_ID))
            .thenReturn(participating)
        `when`(planRepository.save(any(Plan::class.java))).thenAnswer { invocation ->
            invocation.getArgument<Plan>(0).also { plan -> ReflectionTestUtils.setField(plan, "id", 20L) }
        }
        return creator
    }

    private fun meetingParticipant(userId: Long): MeetingParticipant {
        val user = mock(User::class.java)
        val groupMember = mock(GroupMember::class.java)
        val participant = mock(MeetingParticipant::class.java)
        `when`(user.id).thenReturn(userId)
        `when`(groupMember.user).thenReturn(user)
        `when`(participant.groupMember).thenReturn(groupMember)
        return participant
    }

    private fun requestedNotificationCommands(): List<CreateNotificationCommand> =
        mockingDetails(notificationService)
            .invocations
            .filter { invocation -> invocation.method.name == "createAll" }
            .flatMap { invocation -> invocation.arguments.single() as List<*> }
            .filterIsInstance<CreateNotificationCommand>()

    private fun stubPlanList(
        loginGroupMemberId: Long,
        planCreatorId: Long,
        isMeetingCreator: Boolean,
        loginRole: GroupRole = GroupRole.MEMBER,
        type: PlanType = PlanType.LOCATION,
        content: String? = null,
        address: String? = null,
        ended: Boolean = false,
    ) {
        val context = meetingContext(ended = ended)
        val loginGroupMember = mock(GroupMember::class.java)
        val planCreator = mock(GroupMember::class.java)
        val plan = mock(Plan::class.java)
        `when`(loginGroupMember.id).thenReturn(loginGroupMemberId)
        `when`(loginGroupMember.role).thenReturn(loginRole)
        `when`(planCreator.id).thenReturn(planCreatorId)
        `when`(plan.id).thenReturn(20L)
        `when`(plan.createdBy).thenReturn(planCreator)
        `when`(plan.type).thenReturn(type)
        `when`(plan.category).thenReturn(PlanCategory.RESTAURANT)
        `when`(plan.title).thenReturn("맛집")
        `when`(plan.url).thenReturn(if (type == PlanType.LOCATION) "https://example.com/place" else null)
        `when`(plan.content).thenReturn(content)
        `when`(plan.location).thenReturn(address?.let { PlanLocation.unresolved(MapProvider.KAKAO, null, address = it) })
        `when`(plan.createdAt).thenReturn(Instant.parse("2026-09-22T10:30:00Z"))
        `when`(meetingRepository.findActiveById(1L)).thenReturn(context.meeting)
        `when`(groupMemberRepository.findByGroupIdAndUserIdAndWithdrawnAtIsNull(3L, 15L)).thenReturn(loginGroupMember)
        `when`(context.meeting.isCreatedBy(loginGroupMember)).thenReturn(isMeetingCreator)
        `when`(
            planRepository.findPageWithCreator(
                meetingId = 1L,
                category = null,
                pinnedOnly = false,
                cursorPinned = null,
                cursorId = null,
                pageable = PageRequest.of(0, 21),
            ),
        ).thenReturn(listOf(plan))
    }

    private fun stubPlanPinTarget(initiallyPinned: Boolean = false): Plan {
        val context = meetingContext()
        val loginGroupMember = mock(GroupMember::class.java)
        val planCreator = mock(GroupMember::class.java)
        `when`(loginGroupMember.role).thenReturn(GroupRole.MEMBER)
        `when`(planCreator.group).thenReturn(context.group)
        `when`(planCreator.belongsTo(context.group)).thenCallRealMethod()

        val plan =
            Plan.createLocation(
                meeting = context.meeting,
                creator = planCreator,
                category = PlanCategory.RESTAURANT,
                title = "맛집",
                url = "https://example.com/place",
            )
        ReflectionTestUtils.setField(plan, "id", 20L)
        if (initiallyPinned) {
            plan.pin()
        }

        `when`(groupMemberRepository.findByGroupIdAndUserIdAndWithdrawnAtIsNull(3L, 15L)).thenReturn(loginGroupMember)
        `when`(planRepository.findActiveByIdForUpdate(20L)).thenReturn(plan)

        return plan
    }

    private fun stubPlanActionTarget(
        loginIsPlanCreator: Boolean,
        loginIsMeetingCreator: Boolean = false,
        type: PlanType = PlanType.LOCATION,
        locationUrl: String = "https://example.com/place",
    ): PlanActionTarget {
        val context = meetingContext()
        val planCreator = mock(GroupMember::class.java)
        val loginGroupMember = if (loginIsPlanCreator) planCreator else mock(GroupMember::class.java)
        `when`(planCreator.id).thenReturn(10L)
        `when`(planCreator.group).thenReturn(context.group)
        `when`(planCreator.belongsTo(context.group)).thenCallRealMethod()
        if (!loginIsPlanCreator) {
            `when`(loginGroupMember.id).thenReturn(11L)
        }

        val plan =
            when (type) {
                PlanType.LOCATION ->
                    Plan.createLocation(
                        meeting = context.meeting,
                        creator = planCreator,
                        category = PlanCategory.RESTAURANT,
                        title = "맛집",
                        url = locationUrl,
                    )

                PlanType.MEMO ->
                    Plan.createMemo(
                        meeting = context.meeting,
                        creator = planCreator,
                        category = PlanCategory.OTHER,
                        title = "준비물",
                        content = "가".repeat(Plan.CONTENT_MAX_LENGTH),
                    )
            }
        ReflectionTestUtils.setField(plan, "id", 20L)

        `when`(groupMemberRepository.findByGroupIdAndUserIdAndWithdrawnAtIsNull(3L, 15L)).thenReturn(loginGroupMember)
        `when`(planRepository.findByIdWithMeetingAndCreator(20L)).thenReturn(plan)
        `when`(planRepository.findActiveByIdForUpdate(20L)).thenReturn(plan)
        `when`(context.meeting.isCreatedBy(loginGroupMember)).thenReturn(loginIsMeetingCreator)

        return PlanActionTarget(plan)
    }

    private fun stubLocationUpdate(
        loginIsPlanCreator: Boolean = true,
        locationUrl: String = "https://example.com/place",
    ): Plan = stubPlanActionTarget(loginIsPlanCreator = loginIsPlanCreator, locationUrl = locationUrl).plan

    private fun updateLocationPlan(url: String): Plan =
        planUpdateService.updatePlan(
            planId = 20L,
            userId = 15L,
            category = PlanCategory.CAFE,
            title = "  새로운 장소  ",
            url = url,
            content = null,
        )

    private fun resolvedLocation(
        provider: MapProvider = MapProvider.GOOGLE,
        latitude: String = "35.16",
    ): PlanLocation =
        PlanLocation.create(
            provider = provider,
            externalPlaceId = "123",
            placeName = "지도 장소",
            address = "지도 주소",
            latitude = BigDecimal(latitude),
            longitude = BigDecimal("126.85"),
        )

    private fun getPlans() =
        planService.getPlans(
            meetingId = 1L,
            userId = 15L,
            category = null,
            pinnedOnly = false,
            cursor = null,
        )

    private data class MeetingContext(
        val group: Group,
        val meeting: Meeting,
    )

    private data class PlanActionTarget(
        val plan: Plan,
    )

    companion object {
        private const val CREATOR_GROUP_MEMBER_ID = 30L
        private const val KAKAO_MAP_URL = "https://place.map.kakao.com/123456"
    }
}
