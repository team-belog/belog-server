package org.com.belog.auth.controller

import jakarta.validation.Valid
import org.com.belog.auth.code.AuthSuccessCode
import org.com.belog.auth.config.JwtProperties
import org.com.belog.auth.controller.dto.GoogleLoginRequest
import org.com.belog.auth.controller.dto.GoogleLoginResponse
import org.com.belog.auth.controller.dto.TokenReissueResponse
import org.com.belog.auth.controller.swagger.AuthSwagger
import org.com.belog.auth.service.AuthService
import org.com.belog.auth.service.GoogleAuthenticationService
import org.com.belog.global.response.CommonResponse
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.CookieValue
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Duration

@RestController
@RequestMapping("/api/v1/auth")
class AuthController(
    private val authService: AuthService,
    private val googleAuthenticationService: GoogleAuthenticationService,
    private val jwtProperties: JwtProperties,
) : AuthSwagger {
    @PostMapping("/google")
    override fun loginWithGoogle(
        @Valid @RequestBody request: GoogleLoginRequest,
    ): ResponseEntity<CommonResponse<GoogleLoginResponse>> {
        val result = googleAuthenticationService.login(request.authorizationCode, request.redirectUri)
        val response =
            GoogleLoginResponse(
                accessToken = result.tokens.accessToken,
                expiresIn = result.tokens.accessTokenExpiration.seconds,
                onboardingRequired = result.onboardingRequired,
                socialProfileImageUrl = result.socialProfileImageUrl,
            )
        val refreshTokenCookie = jwtProperties.refreshTokenCookie(result.tokens.refreshToken, result.tokens.refreshTokenExpiration)

        return ResponseEntity
            .status(AuthSuccessCode.GOOGLE_LOGIN_SUCCESS.status)
            .header(HttpHeaders.SET_COOKIE, refreshTokenCookie.toString())
            .body(CommonResponse.success(AuthSuccessCode.GOOGLE_LOGIN_SUCCESS, response))
    }

    @PostMapping("/refresh")
    override fun reissueTokens(
        @CookieValue(REFRESH_TOKEN_COOKIE_NAME) refreshToken: String,
    ): ResponseEntity<CommonResponse<TokenReissueResponse>> {
        val result = authService.reissueTokens(refreshToken)
        val response =
            TokenReissueResponse(
                accessToken = result.tokens.accessToken,
                expiresIn = result.tokens.accessTokenExpiration.seconds,
                onboardingRequired = result.onboardingRequired,
            )
        val refreshTokenCookie = jwtProperties.refreshTokenCookie(result.tokens.refreshToken, result.tokens.refreshTokenExpiration)

        return ResponseEntity
            .status(AuthSuccessCode.TOKEN_REISSUE_SUCCESS.status)
            .header(HttpHeaders.SET_COOKIE, refreshTokenCookie.toString())
            .body(CommonResponse.success(AuthSuccessCode.TOKEN_REISSUE_SUCCESS, response))
    }

    @PostMapping("/logout")
    override fun logout(
        @CookieValue(name = REFRESH_TOKEN_COOKIE_NAME, required = false) refreshToken: String?,
    ): ResponseEntity<Void> {
        refreshToken
            ?.takeIf { it.isNotBlank() }
            ?.let(authService::logout)

        return ResponseEntity
            .noContent()
            .header(HttpHeaders.SET_COOKIE, jwtProperties.refreshTokenCookie("", Duration.ZERO).toString())
            .build()
    }
}
