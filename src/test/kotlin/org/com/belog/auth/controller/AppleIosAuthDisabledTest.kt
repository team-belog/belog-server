package org.com.belog.auth.controller

import org.com.belog.auth.config.JwtTokenConfig
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@WebMvcTest(controllers = [AppleIosAuthController::class], properties = ["auth.apple.enabled=false"])
@Import(AppleIosMvcSecurity::class)
@ActiveProfiles("test")
class AppleIosAuthDisabledTest {
    @Autowired
    private lateinit var mockMvc: MockMvc

    @MockitoBean(name = JwtTokenConfig.ACCESS_TOKEN_JWT_DECODER)
    private lateinit var jwtDecoder: JwtDecoder

    @Test
    fun `Apple 인증이 비활성화되면 iOS 로그인 시작 경로가 등록되지 않는다`() {
        mockMvc.perform(post("/api/v1/auth/apple/ios/start")).andExpect(status().isNotFound)
    }
}
