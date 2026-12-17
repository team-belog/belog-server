package org.com.belog.auth

import com.nimbusds.jose.jwk.Curve
import com.nimbusds.jose.jwk.gen.ECKeyGenerator
import jakarta.servlet.http.Cookie
import org.com.belog.auth.code.AuthErrorCode
import org.com.belog.auth.config.APPLE_WEB_CALLBACK_PATH
import org.com.belog.auth.config.APPLE_WEB_START_PATH
import org.com.belog.auth.domain.AppleLoginPlatform
import org.com.belog.auth.domain.AppleUserInfo
import org.com.belog.auth.infrastructure.AppleTokenClient
import org.com.belog.auth.repository.AppleLoginAttemptRepository
import org.com.belog.global.error.BusinessException
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.Test
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.HttpHeaders
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.web.util.UriComponentsBuilder
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.mysql.MySQLContainer
import java.sql.Timestamp
import java.time.Instant
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

@SpringBootTest(properties = ["spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=none"])
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class AppleLoginIntegrationTest {
    @Autowired
    private lateinit var attemptRepository: AppleLoginAttemptRepository

    @Autowired
    private lateinit var jdbcClient: JdbcClient

    @Autowired
    private lateinit var mockMvc: MockMvc

    @MockitoBean
    private lateinit var tokenClient: AppleTokenClient

    @Test
    fun `Apple 웹 콜백 성공 후 쿠키로 Access Token을 받고 같은 콜백은 다시 사용할 수 없다`() {
        val start = startWebLogin()
        val stateCookie = assertNotNull(start.getCookie(STATE_COOKIE_NAME))
        val appleUrl = assertNotNull(start.getHeader(HttpHeaders.LOCATION))
        val appleAuthorization = UriComponentsBuilder.fromUriString(appleUrl).build()
        val nonce = assertNotNull(appleAuthorization.queryParams.getFirst("nonce"))
        assertEquals("appleid.apple.com", appleAuthorization.host)
        assertEquals("/auth/authorize", appleAuthorization.path)
        assertEquals(stateCookie.value, appleAuthorization.queryParams.getFirst("state"))
        assertEquals("form_post", appleAuthorization.queryParams.getFirst("response_mode"))
        assertEquals("example.belog.web", appleAuthorization.queryParams.getFirst("client_id"))
        `when`(tokenClient.exchangeAndVerify(AppleLoginPlatform.WEB, "apple-code", nonce))
            .thenReturn(AppleUserInfo("apple-web-subject", "web-user@privaterelay.appleid.com"))

        val callback =
            mockMvc
                .perform(
                    post(APPLE_WEB_CALLBACK_PATH)
                        .secure(true)
                        .header(HttpHeaders.ORIGIN, APPLE_ORIGIN)
                        .cookie(stateCookie)
                        .formField("state", stateCookie.value)
                        .formField("code", "apple-code"),
                ).andExpect(status().isSeeOther)
                .andExpect(header().string(HttpHeaders.LOCATION, "$RESULT_URL&appleLogin=success"))
                .andExpect(cookie().doesNotExist(STATE_COOKIE_NAME))
                .andExpect(cookie().httpOnly("refresh_token", true))
                .andReturn()
                .response

        mockMvc
            .perform(
                post("/api/v1/auth/refresh")
                    .secure(true)
                    .header(HttpHeaders.ORIGIN, FRONTEND_ORIGIN)
                    .cookie(assertNotNull(callback.getCookie("refresh_token"))),
            ).andExpect(status().isOk)
            .andExpect(jsonPath("$.data.accessToken").isNotEmpty)

        mockMvc
            .perform(
                post(APPLE_WEB_CALLBACK_PATH)
                    .secure(true)
                    .header(HttpHeaders.ORIGIN, APPLE_ORIGIN)
                    .cookie(stateCookie)
                    .formField("state", stateCookie.value)
                    .formField("code", "apple-code"),
            ).andExpect(status().isSeeOther)
            .andExpect(header().string(HttpHeaders.LOCATION, "$RESULT_URL&appleLogin=failed"))
            .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
    }

    @Test
    fun `브라우저의 쿠키와 다른 state는 코드 교환 전에 거부한다`() {
        val attempt = attemptRepository.create(AppleLoginPlatform.WEB)

        mockMvc
            .perform(
                post(APPLE_WEB_CALLBACK_PATH)
                    .secure(true)
                    .header(HttpHeaders.ORIGIN, APPLE_ORIGIN)
                    .cookie(Cookie(STATE_COOKIE_NAME, "state-from-another-browser"))
                    .formField("state", attempt.id)
                    .formField("code", "apple-code"),
            ).andExpect(status().isSeeOther)
            .andExpect(header().string(HttpHeaders.LOCATION, "$RESULT_URL&appleLogin=failed"))
            .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))

        verifyNoInteractions(tokenClient)
    }

    @Test
    fun `Apple 로그인을 취소하면 시도를 만료시키고 세션 없이 결과 페이지로 이동한다`() {
        val attempt = attemptRepository.create(AppleLoginPlatform.WEB)

        mockMvc
            .perform(
                post(APPLE_WEB_CALLBACK_PATH)
                    .secure(true)
                    .header(HttpHeaders.ORIGIN, "null")
                    .cookie(Cookie(STATE_COOKIE_NAME, attempt.id))
                    .formField("state", attempt.id)
                    .formField("error", "user_cancelled_authorize"),
            ).andExpect(status().isSeeOther)
            .andExpect(header().string(HttpHeaders.LOCATION, "$RESULT_URL&appleLogin=cancelled"))
            .andExpect(cookie().doesNotExist(STATE_COOKIE_NAME))
            .andExpect(cookie().doesNotExist("refresh_token"))

        mockMvc
            .perform(
                post(APPLE_WEB_CALLBACK_PATH)
                    .secure(true)
                    .header(HttpHeaders.ORIGIN, "null")
                    .cookie(Cookie(STATE_COOKIE_NAME, attempt.id))
                    .formField("state", attempt.id)
                    .formField("error", "user_cancelled_authorize"),
            ).andExpect(status().isSeeOther)
            .andExpect(header().string(HttpHeaders.LOCATION, "$RESULT_URL&appleLogin=failed"))
            .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))

        verifyNoInteractions(tokenClient)
    }

    @Test
    fun `웹 로그인 처리 중 서버 오류가 발생하면 세션 없이 실패 페이지로 이동한다`() {
        val attempt = attemptRepository.create(AppleLoginPlatform.WEB)
        `when`(tokenClient.exchangeAndVerify(AppleLoginPlatform.WEB, "apple-code", attempt.nonce))
            .thenThrow(IllegalStateException("Apple 웹 로그인 처리 실패"))

        mockMvc
            .perform(
                post(APPLE_WEB_CALLBACK_PATH)
                    .secure(true)
                    .header(HttpHeaders.ORIGIN, APPLE_ORIGIN)
                    .cookie(Cookie(STATE_COOKIE_NAME, attempt.id))
                    .formField("state", attempt.id)
                    .formField("code", "apple-code"),
            ).andExpect(status().isSeeOther)
            .andExpect(header().string(HttpHeaders.LOCATION, "$RESULT_URL&appleLogin=failed"))
            .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
    }

    private fun startWebLogin(): MockHttpServletResponse =
        mockMvc
            .perform(post(APPLE_WEB_START_PATH).secure(true).header(HttpHeaders.ORIGIN, FRONTEND_ORIGIN))
            .andExpect(status().isSeeOther)
            .andExpect(cookie().secure(STATE_COOKIE_NAME, true))
            .andExpect(cookie().httpOnly(STATE_COOKIE_NAME, true))
            .andExpect(cookie().path(STATE_COOKIE_NAME, "/"))
            .andExpect(cookie().maxAge(STATE_COOKIE_NAME, 300))
            .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("SameSite=None")))
            .andReturn()
            .response

    @Test
    fun `다른 플랫폼의 요청은 로그인 시도를 소비할 수 없다`() {
        val attempt = attemptRepository.create(AppleLoginPlatform.WEB)

        val exception =
            assertFailsWith<BusinessException> { attemptRepository.consume(attempt.id, AppleLoginPlatform.IOS) }

        assertEquals(AuthErrorCode.INVALID_APPLE_LOGIN_ATTEMPT, exception.errorCode)
        assertEquals(attempt.nonce, attemptRepository.consume(attempt.id, AppleLoginPlatform.WEB))
    }

    @Test
    fun `만료된 로그인 시도는 거부하고 새 시도를 만들 때 정리한다`() {
        val attempt = attemptRepository.create(AppleLoginPlatform.IOS)
        jdbcClient
            .sql("UPDATE apple_login_attempts SET expires_at = :expiresAt WHERE id = :id")
            .param("expiresAt", Timestamp.from(Instant.now().minusSeconds(1)))
            .param("id", attempt.id)
            .update()

        val exception =
            assertFailsWith<BusinessException> { attemptRepository.consume(attempt.id, AppleLoginPlatform.IOS) }
        attemptRepository.create(AppleLoginPlatform.IOS)

        assertEquals(AuthErrorCode.INVALID_APPLE_LOGIN_ATTEMPT, exception.errorCode)
        assertEquals(
            0,
            jdbcClient
                .sql("SELECT COUNT(*) FROM apple_login_attempts WHERE id = :id")
                .param("id", attempt.id)
                .query(Int::class.javaObjectType)
                .single(),
        )
    }

    @Test
    fun `동시에 같은 시도를 사용하면 한 요청만 nonce를 받는다`() {
        val attempt = attemptRepository.create(AppleLoginPlatform.IOS)
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)

        try {
            val calls =
                List(2) {
                    executor.submit<Any> {
                        start.await()
                        try {
                            attemptRepository.consume(attempt.id, AppleLoginPlatform.IOS)
                        } catch (exception: BusinessException) {
                            exception.errorCode
                        }
                    }
                }
            start.countDown()

            assertEquals(
                setOf<Any>(attempt.nonce, AuthErrorCode.INVALID_APPLE_LOGIN_ATTEMPT),
                calls.map { it.get(10, TimeUnit.SECONDS) }.toSet(),
            )
        } finally {
            executor.shutdownNow()
        }
    }

    companion object {
        private const val APPLE_ORIGIN = "https://appleid.apple.com"
        private const val FRONTEND_ORIGIN = "https://example.com"
        private const val RESULT_URL = "$FRONTEND_ORIGIN/oauth/apple/complete?from=login"
        private const val STATE_COOKIE_NAME = "__Host-belog_apple_state"

        @Container
        @ServiceConnection
        @JvmField
        val mysql = MySQLContainer("mysql:8.4")

        @JvmStatic
        @DynamicPropertySource
        fun appleProperties(registry: DynamicPropertyRegistry) {
            val key = ECKeyGenerator(Curve.P_256).generate().toECPrivateKey()
            registry.add("auth.apple.enabled") { true }
            registry.add("auth.apple.ios-client-id") { "example.belog.ios" }
            registry.add("auth.apple.web-client-id") { "example.belog.web" }
            registry.add("auth.apple.web-redirect-uri") { "https://api.example.com/api/v1/auth/apple/web/callback" }
            registry.add("auth.apple.web-result-redirect-uri") { RESULT_URL }
            registry.add("auth.apple.team-id") { "test-team" }
            registry.add("auth.apple.key-id") { "test-key" }
            registry.add("auth.apple.private-key-base64") { Base64.getEncoder().encodeToString(key.encoded) }
            registry.add("app.cors.allowed-origins") { FRONTEND_ORIGIN }
        }
    }
}
