package org.com.belog.auth.controller

import org.com.belog.auth.config.JwtProperties
import org.springframework.http.ResponseCookie
import java.time.Duration

internal const val REFRESH_TOKEN_COOKIE_NAME = "refresh_token"

internal fun JwtProperties.refreshTokenCookie(
    token: String,
    maxAge: Duration,
): ResponseCookie =
    ResponseCookie
        .from(REFRESH_TOKEN_COOKIE_NAME, token)
        .httpOnly(true)
        .secure(refreshCookieSecure)
        .sameSite(refreshCookieSameSite)
        .path("/api/v1/auth")
        .maxAge(maxAge)
        .build()
