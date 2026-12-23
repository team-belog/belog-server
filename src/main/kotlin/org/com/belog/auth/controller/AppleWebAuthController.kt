package org.com.belog.auth.controller

import org.com.belog.auth.code.AuthErrorCode
import org.com.belog.auth.config.APPLE_ISSUER
import org.com.belog.auth.config.APPLE_WEB_CALLBACK_PATH
import org.com.belog.auth.config.APPLE_WEB_START_PATH
import org.com.belog.auth.config.AppleAuthProperties
import org.com.belog.auth.config.JwtProperties
import org.com.belog.auth.controller.dto.AppleWebCallbackForm
import org.com.belog.auth.controller.swagger.AppleWebAuthSwagger
import org.com.belog.auth.domain.AppleLoginAttempt
import org.com.belog.auth.domain.AppleLoginPlatform
import org.com.belog.auth.service.AppleAuthenticationService
import org.com.belog.global.error.BusinessException
import org.slf4j.LoggerFactory
import org.slf4j.event.Level
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.http.CacheControl
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseCookie
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.CookieValue
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.util.UriComponentsBuilder
import java.net.URI

@RestController
@ConditionalOnProperty(prefix = "auth.apple", name = ["enabled"], havingValue = "true")
class AppleWebAuthController(
    private val appleAuthenticationService: AppleAuthenticationService,
    private val appleProperties: AppleAuthProperties,
    private val jwtProperties: JwtProperties,
) : AppleWebAuthSwagger {
    @PostMapping(APPLE_WEB_START_PATH)
    override fun startWebLogin(): ResponseEntity<Void> {
        val attempt = appleAuthenticationService.start(AppleLoginPlatform.WEB)
        val authorizationUri =
            UriComponentsBuilder
                .fromUriString("$APPLE_ISSUER/auth/authorize")
                .queryParam("client_id", "{clientId}")
                .queryParam("redirect_uri", "{redirectUri}")
                .queryParam("response_type", "code")
                .queryParam("response_mode", "form_post")
                .queryParam("scope", "email")
                .queryParam("state", attempt.id)
                .queryParam("nonce", attempt.nonce)
                .encode()
                .buildAndExpand(appleProperties.webClientId, appleProperties.webRedirectUri.toString())
                .toUri()

        return redirect(authorizationUri)
            .header(HttpHeaders.SET_COOKIE, stateCookie(attempt.id).toString())
            .build()
    }

    @PostMapping(APPLE_WEB_CALLBACK_PATH, consumes = [MediaType.APPLICATION_FORM_URLENCODED_VALUE])
    override fun completeWebLogin(
        @CookieValue(name = STATE_COOKIE_NAME, required = false) browserState: String?,
        @ModelAttribute form: AppleWebCallbackForm,
    ): ResponseEntity<Void> =
        try {
            val (state, code, error) = form
            if (state.isNullOrBlank() || state != browserState) {
                throw BusinessException(AuthErrorCode.INVALID_APPLE_LOGIN_ATTEMPT)
            }
            if (code.isNullOrBlank() == error.isNullOrBlank()) {
                throw BusinessException(AuthErrorCode.INVALID_APPLE_AUTHORIZATION_CODE)
            }
            if (code.isNullOrBlank()) {
                appleAuthenticationService.cancel(AppleLoginPlatform.WEB, state)
                redirectToFrontend(if (error == APPLE_LOGIN_CANCELLED) "cancelled" else "failed").build()
            } else {
                val result = appleAuthenticationService.login(AppleLoginPlatform.WEB, state, code)
                val refreshCookie = jwtProperties.refreshTokenCookie(result.tokens.refreshToken, result.tokens.refreshTokenExpiration)
                redirectToFrontend("success")
                    .header(HttpHeaders.SET_COOKIE, refreshCookie.toString())
                    .build()
            }
        } catch (exception: BusinessException) {
            val level = if (exception.errorCode.status.is5xxServerError) Level.ERROR else Level.WARN
            log.atLevel(level).log("Apple web callback rejected: code={}", exception.errorCode.code)
            redirectToFrontend("failed").build()
        } catch (exception: RuntimeException) {
            log.error("Unexpected Apple web callback failure", exception)
            redirectToFrontend("failed").build()
        }

    private fun redirectToFrontend(result: String): ResponseEntity.BodyBuilder {
        val location =
            UriComponentsBuilder
                .fromUri(appleProperties.webResultRedirectUri)
                .replaceQueryParam("appleLogin", result)
                .build(true)
                .toUri()
        return redirect(location)
    }

    private fun redirect(location: URI): ResponseEntity.BodyBuilder =
        ResponseEntity
            .status(HttpStatus.SEE_OTHER)
            .location(location)
            .cacheControl(CacheControl.noStore())

    private fun stateCookie(value: String): ResponseCookie =
        ResponseCookie
            .from(STATE_COOKIE_NAME, value)
            .httpOnly(true)
            .secure(true)
            .sameSite("None")
            .path("/")
            .maxAge(AppleLoginAttempt.TTL)
            .build()

    companion object {
        private val log = LoggerFactory.getLogger(AppleWebAuthController::class.java)
        private const val STATE_COOKIE_NAME = "__Host-belog_apple_state"
        private const val APPLE_LOGIN_CANCELLED = "user_cancelled_authorize"
    }
}
