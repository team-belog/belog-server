package org.com.belog.prelog.controller

import org.com.belog.auth.infrastructure.JwtTokenProvider
import org.com.belog.group.domain.Group
import org.com.belog.group.domain.GroupMember
import org.com.belog.group.domain.InviteCode
import org.com.belog.group.repository.GroupMemberRepository
import org.com.belog.group.repository.GroupRepository
import org.com.belog.meeting.domain.Meeting
import org.com.belog.meeting.domain.MeetingDateRange
import org.com.belog.meeting.repository.MeetingRepository
import org.com.belog.prelog.domain.LocationResolutionStatus
import org.com.belog.prelog.domain.MapProvider
import org.com.belog.prelog.domain.Plan
import org.com.belog.prelog.domain.PlanCategory
import org.com.belog.prelog.domain.PlanLocation
import org.com.belog.prelog.infrastructure.kakao.KakaoMapLocationResolver
import org.com.belog.prelog.repository.PlanRepository
import org.com.belog.prelog.service.result.PlanLocationResolution
import org.com.belog.user.domain.Bank
import org.com.belog.user.domain.BankAccount
import org.com.belog.user.domain.SocialProvider
import org.com.belog.user.domain.User
import org.com.belog.user.repository.UserRepository
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.mysql.MySQLContainer
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class PlanUpdateIntegrationTest {
    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var groupRepository: GroupRepository

    @Autowired
    private lateinit var groupMemberRepository: GroupMemberRepository

    @Autowired
    private lateinit var meetingRepository: MeetingRepository

    @Autowired
    private lateinit var planRepository: PlanRepository

    @MockitoBean
    private lateinit var kakaoMapLocationResolver: KakaoMapLocationResolver

    @Test
    fun `장소 계획을 수정하면 상세 목록 지도에 변경된 정보가 반영된다`() {
        val context = savePlanContext("1")
        val location =
            PlanLocation.create(
                provider = MapProvider.KAKAO,
                externalPlaceId = "456",
                placeName = "새 계획 장소",
                address = "새 장소 주소",
                latitude = BigDecimal("37.55"),
                longitude = BigDecimal("126.98"),
            )
        stubLocationResolution(PlanLocationResolution.Resolved(location))

        updatePlan(context)

        assertUpdatedDetailAndList(context, expectedAddress = "새 장소 주소")
        getMapPlans(context)
            .andExpect(jsonPath("$.data.items", hasSize<Any>(1)))
            .andExpect(jsonPath("$.data.items[0].planId").value(context.planId))
            .andExpect(jsonPath("$.data.items[0].category").value("CAFE"))
            .andExpect(jsonPath("$.data.items[0].title").value("새 계획 장소"))
            .andExpect(jsonPath("$.data.items[0].url").value(NEW_URL))
            .andExpect(jsonPath("$.data.items[0].address").value("새 장소 주소"))
            .andExpect(jsonPath("$.data.items[0].latitude").value(37.55))
            .andExpect(jsonPath("$.data.items[0].longitude").value(126.98))
    }

    @Test
    fun `새 링크에서 위치 추출에 실패하면 이전 좌표를 지우고 지도 목록에서 제외한다`() {
        val context = savePlanContext("2")
        stubLocationResolution(PlanLocationResolution.ProviderFailed(MapProvider.KAKAO, externalPlaceId = "456"))
        getMapPlans(context)
            .andExpect(jsonPath("$.data.items[0].planId").value(context.planId))

        updatePlan(context)

        assertUpdatedDetailAndList(context, expectedAddress = null)
        getMapPlans(context)
            .andExpect(jsonPath("$.data.items").isEmpty)

        val persistedPlan = planRepository.findById(context.planId).orElseThrow()
        assertEquals(LocationResolutionStatus.FAILED, persistedPlan.locationStatus)
        val location = requireNotNull(persistedPlan.location)
        assertNull(location.latitude)
        assertNull(location.longitude)
    }

    private fun stubLocationResolution(resolution: PlanLocationResolution) {
        `when`(kakaoMapLocationResolver.provider).thenReturn(MapProvider.KAKAO)
        `when`(kakaoMapLocationResolver.resolve(NEW_URL)).thenReturn(resolution)
    }

    private fun updatePlan(context: PlanContext) {
        mockMvc
            .perform(
                put("/api/v1/plans/{planId}", context.planId)
                    .header(HttpHeaders.AUTHORIZATION, context.authorization)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"category":"CAFE","title":"새 계획 장소","url":"$NEW_URL"}"""),
            ).andExpect(status().isOk)
            .andExpect(jsonPath("$.code").value("PRE_LOG-S004"))
    }

    private fun assertUpdatedDetailAndList(
        context: PlanContext,
        expectedAddress: String?,
    ) {
        mockMvc
            .perform(
                get("/api/v1/plans/{planId}", context.planId)
                    .header(HttpHeaders.AUTHORIZATION, context.authorization),
            ).andExpect(status().isOk)
            .andExpect(jsonPath("$.data.planId").value(context.planId))
            .andExpect(jsonPath("$.data.category").value("CAFE"))
            .andExpect(jsonPath("$.data.title").value("새 계획 장소"))
            .andExpect(jsonPath("$.data.url").value(NEW_URL))

        mockMvc
            .perform(
                get("/api/v1/meetings/{meetingId}/pre-log/plans", context.meetingId)
                    .header(HttpHeaders.AUTHORIZATION, context.authorization),
            ).andExpect(status().isOk)
            .andExpect(jsonPath("$.data.items", hasSize<Any>(1)))
            .andExpect(jsonPath("$.data.items[0].planId").value(context.planId))
            .andExpect(jsonPath("$.data.items[0].category").value("CAFE"))
            .andExpect(jsonPath("$.data.items[0].title").value("새 계획 장소"))
            .andExpect(jsonPath("$.data.items[0].url").value(NEW_URL))
            .andExpect(
                if (expectedAddress == null) {
                    jsonPath("$.data.items[0].content").value(nullValue())
                } else {
                    jsonPath("$.data.items[0].content").value(expectedAddress)
                },
            )
    }

    private fun getMapPlans(context: PlanContext): ResultActions =
        mockMvc
            .perform(
                get("/api/v1/meetings/{meetingId}/pre-log/map-plans", context.meetingId)
                    .header(HttpHeaders.AUTHORIZATION, context.authorization),
            ).andExpect(status().isOk)

    private fun savePlanContext(fixtureId: String): PlanContext {
        val user =
            userRepository.save(
                User
                    .createSocialUser(
                        email = "plan-update-$fixtureId@example.com",
                        provider = SocialProvider.GOOGLE,
                        providerUserId = "plan-update-$fixtureId",
                    ).apply {
                        completeOnboarding(
                            profileImageObjectKey = null,
                            nickname = "장소테스트$fixtureId",
                            lastName = "홍",
                            firstName = "길동",
                            bankAccount = BankAccount.create(Bank.KB_KOOKMIN, "123456789012"),
                            completedAt = Instant.parse("2026-09-20T00:00:00Z"),
                        )
                    },
            )
        val group = groupRepository.save(Group.create("장소 수정 테스트 $fixtureId", null, InviteCode.create("PRE00$fixtureId")))
        val member = groupMemberRepository.save(GroupMember.createOwner(group, user))
        val meeting =
            meetingRepository.save(
                Meeting.createFixed(
                    group = group,
                    creator = member,
                    name = "장소 수정 테스트",
                    location = "광주",
                    dateRange = MeetingDateRange(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 2)),
                    confirmedAt = Instant.parse("2026-09-22T00:00:00Z"),
                    currentDate = LocalDate.of(2026, 9, 22),
                ),
            )
        val plan =
            Plan.createLocation(meeting, member, PlanCategory.RESTAURANT, "기존 계획 장소", "https://place.map.kakao.com/123")
        plan.resolveLocation(
            PlanLocation.create(
                provider = MapProvider.KAKAO,
                externalPlaceId = "123",
                placeName = "기존 계획 장소",
                address = "기존 장소 주소",
                latitude = BigDecimal("35.15"),
                longitude = BigDecimal("126.85"),
            ),
        )
        val savedPlan = planRepository.saveAndFlush(plan)
        val token = jwtTokenProvider.createTokens(requireNotNull(user.id)).accessToken

        return PlanContext(
            planId = requireNotNull(savedPlan.id),
            meetingId = requireNotNull(meeting.id),
            authorization = "Bearer $token",
        )
    }

    private data class PlanContext(
        val planId: Long,
        val meetingId: Long,
        val authorization: String,
    )

    companion object {
        private const val NEW_URL = "https://place.map.kakao.com/456"

        @Container
        @ServiceConnection
        @JvmField
        val mysql = MySQLContainer("mysql:8.4")
    }
}
