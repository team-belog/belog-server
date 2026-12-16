package org.com.belog.auth.service

import org.com.belog.auth.domain.AuthTokens
import org.com.belog.auth.infrastructure.JwtTokenProvider
import org.com.belog.user.domain.User
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.time.Duration
import kotlin.test.assertEquals

class AuthServiceTest {
    private val jwtTokenProvider = mock(JwtTokenProvider::class.java)
    private val refreshTokenService = mock(RefreshTokenService::class.java)
    private val authService = AuthService(jwtTokenProvider, refreshTokenService)

    @Test
    fun `유효한 Refresh Token으로 새로운 토큰을 발급한다`() {
        val tokens =
            AuthTokens(
                accessToken = "new-access-token",
                refreshToken = "new-refresh-token",
                accessTokenExpiration = Duration.ofMinutes(30),
                refreshTokenExpiration = Duration.ofDays(14),
            )
        `when`(jwtTokenProvider.extractUserIdFromRefreshToken("current-refresh-token")).thenReturn(1L)
        `when`(jwtTokenProvider.createTokens(1L)).thenReturn(tokens)
        `when`(
            refreshTokenService.validateAndRotate(
                userId = 1L,
                currentRefreshToken = "current-refresh-token",
                newRefreshToken = "new-refresh-token",
                expiration = Duration.ofDays(14),
            ),
        ).thenReturn(mock(User::class.java))

        val result = authService.reissueTokens("current-refresh-token")

        assertEquals(tokens, result.tokens)
    }

    @Test
    fun `로그아웃하면 현재 Refresh Token을 삭제한다`() {
        `when`(jwtTokenProvider.extractUserIdFromRefreshToken("refresh-token")).thenReturn(1L)

        authService.logout("refresh-token")

        verify(refreshTokenService).deleteIfMatches(1L, "refresh-token")
    }
}
