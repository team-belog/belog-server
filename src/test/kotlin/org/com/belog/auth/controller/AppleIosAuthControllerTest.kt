package org.com.belog.auth.controller

import org.com.belog.auth.code.AuthErrorCode
import org.com.belog.auth.config.BearerAuthenticationEntryPoint
import org.com.belog.auth.config.JwtProperties
import org.com.belog.auth.config.JwtTokenConfig
import org.com.belog.auth.config.SecurityConfig
import org.com.belog.auth.domain.AppleLoginAttempt
import org.com.belog.auth.domain.AppleLoginPlatform
import org.com.belog.auth.domain.AuthTokens
import org.com.belog.auth.domain.SocialLoginResult
import org.com.belog.auth.service.AppleAuthenticationService
import org.com.belog.global.error.BusinessException
import org.junit.jupiter.api.Test
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Duration

@WebMvcTest(controllers = [AppleIosAuthController::class], properties = ["auth.apple.enabled=true"])
@Import(AppleIosMvcSecurity::class)
@ActiveProfiles("test")
class AppleIosAuthControllerTest {
    @Autowired
    private lateinit var mockMvc: MockMvc

    @MockitoBean
    private lateinit var appleAuthenticationService: AppleAuthenticationService

    @MockitoBean
    private lateinit var jwtProperties: JwtProperties

    @MockitoBean(name = JwtTokenConfig.ACCESS_TOKEN_JWT_DECODER)
    private lateinit var jwtDecoder: JwtDecoder

    @Test
    fun `인증 헤더 없이 iOS 로그인 시도 ID와 nonce를 발급한다`() {
        `when`(appleAuthenticationService.start(AppleLoginPlatform.IOS))
            .thenReturn(AppleLoginAttempt(id = ATTEMPT_ID, nonce = "apple-nonce"))

        mockMvc
            .perform(post("/api/v1/auth/apple/ios/start"))
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.code").value("AUTH-S003"))
            .andExpect(jsonPath("$.data.attemptId").value(ATTEMPT_ID))
            .andExpect(jsonPath("$.data.nonce").value("apple-nonce"))
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
            .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
    }

    @Test
    fun `이전 Access Token이 포함되어도 Apple 인가 코드로 서비스 토큰을 발급한다`() {
        `when`(jwtProperties.refreshCookieSecure).thenReturn(true)
        `when`(jwtProperties.refreshCookieSameSite).thenReturn("Lax")
        val tokens = AuthTokens("access-token", "refresh-token", Duration.ofMinutes(30), Duration.ofDays(14))
        `when`(appleAuthenticationService.login(AppleLoginPlatform.IOS, ATTEMPT_ID, "apple-code"))
            .thenReturn(SocialLoginResult(tokens = tokens, onboardingRequired = true))

        mockMvc
            .perform(loginRequest().header(HttpHeaders.AUTHORIZATION, "Bearer expired-access-token"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.code").value("AUTH-S004"))
            .andExpect(jsonPath("$.data.accessToken").value("access-token"))
            .andExpect(jsonPath("$.data.expiresIn").value(1800))
            .andExpect(jsonPath("$.data.onboardingRequired").value(true))
            .andExpect(jsonPath("$.data.refreshToken").doesNotExist())
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
            .andExpect(cookie().value("refresh_token", "refresh-token"))
            .andExpect(cookie().httpOnly("refresh_token", true))
            .andExpect(cookie().secure("refresh_token", true))
            .andExpect(cookie().path("refresh_token", "/api/v1/auth"))
            .andExpect(cookie().maxAge("refresh_token", 1_209_600))

        verifyNoInteractions(jwtDecoder)
    }

    @Test
    fun `인가 코드가 비어 있으면 서비스를 호출하지 않는다`() {
        mockMvc
            .perform(loginRequest("""{"attemptId":"$ATTEMPT_ID","authorizationCode":""}"""))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("CMN-E001"))
            .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))

        verifyNoInteractions(appleAuthenticationService)
    }

    @Test
    fun `유효하지 않은 로그인 시도에는 Refresh Token 쿠키를 발급하지 않는다`() {
        `when`(appleAuthenticationService.login(AppleLoginPlatform.IOS, ATTEMPT_ID, "apple-code"))
            .thenThrow(BusinessException(AuthErrorCode.INVALID_APPLE_LOGIN_ATTEMPT))

        mockMvc
            .perform(loginRequest())
            .andExpect(status().isUnauthorized)
            .andExpect(jsonPath("$.code").value("AUTH-E007"))
            .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
    }

    private fun loginRequest(body: String = """{"attemptId":"$ATTEMPT_ID","authorizationCode":"apple-code"}""") =
        post("/api/v1/auth/apple/ios")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body)

    companion object {
        private const val ATTEMPT_ID = "1234567890123456789012345678901234567890123"
    }
}

@TestConfiguration(proxyBeanMethods = false)
@EnableWebSecurity
@Import(SecurityConfig::class, BearerAuthenticationEntryPoint::class)
class AppleIosMvcSecurity
