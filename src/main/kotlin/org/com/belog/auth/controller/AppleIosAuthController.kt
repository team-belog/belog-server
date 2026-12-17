package org.com.belog.auth.controller

import jakarta.validation.Valid
import org.com.belog.auth.code.AuthSuccessCode
import org.com.belog.auth.config.JwtProperties
import org.com.belog.auth.controller.dto.AppleIosLoginRequest
import org.com.belog.auth.controller.dto.AppleIosLoginResponse
import org.com.belog.auth.controller.dto.AppleLoginAttemptResponse
import org.com.belog.auth.controller.swagger.AppleIosAuthSwagger
import org.com.belog.auth.domain.AppleLoginPlatform
import org.com.belog.auth.service.AppleAuthenticationService
import org.com.belog.global.response.CommonResponse
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.http.CacheControl
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/auth/apple/ios")
@ConditionalOnProperty(prefix = "auth.apple", name = ["enabled"], havingValue = "true")
class AppleIosAuthController(
    private val appleAuthenticationService: AppleAuthenticationService,
    private val jwtProperties: JwtProperties,
) : AppleIosAuthSwagger {
    @PostMapping("/start")
    override fun startIosLogin(): ResponseEntity<CommonResponse<AppleLoginAttemptResponse>> {
        val attempt = appleAuthenticationService.start(AppleLoginPlatform.IOS)
        val response = AppleLoginAttemptResponse(attemptId = attempt.id, nonce = attempt.nonce)
        val success = AuthSuccessCode.APPLE_LOGIN_ATTEMPT_CREATED

        return ResponseEntity
            .status(success.status)
            .cacheControl(CacheControl.noStore())
            .body(CommonResponse.success(success, response))
    }

    @PostMapping(consumes = [MediaType.APPLICATION_JSON_VALUE])
    override fun loginWithAppleIos(
        @Valid @RequestBody request: AppleIosLoginRequest,
    ): ResponseEntity<CommonResponse<AppleIosLoginResponse>> {
        val result = appleAuthenticationService.login(AppleLoginPlatform.IOS, request.attemptId, request.authorizationCode)
        val response =
            AppleIosLoginResponse(
                accessToken = result.tokens.accessToken,
                expiresIn = result.tokens.accessTokenExpiration.seconds,
                onboardingRequired = result.onboardingRequired,
            )
        val refreshTokenCookie = jwtProperties.refreshTokenCookie(result.tokens.refreshToken, result.tokens.refreshTokenExpiration)
        val success = AuthSuccessCode.APPLE_LOGIN_SUCCESS

        return ResponseEntity
            .status(success.status)
            .cacheControl(CacheControl.noStore())
            .header(HttpHeaders.SET_COOKIE, refreshTokenCookie.toString())
            .body(CommonResponse.success(success, response))
    }
}
