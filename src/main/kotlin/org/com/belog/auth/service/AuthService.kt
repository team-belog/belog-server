package org.com.belog.auth.service

import org.com.belog.auth.domain.TokenReissueResult
import org.com.belog.auth.infrastructure.JwtTokenProvider
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class AuthService(
    private val jwtTokenProvider: JwtTokenProvider,
    private val refreshTokenService: RefreshTokenService,
) {
    @Transactional
    fun reissueTokens(refreshToken: String): TokenReissueResult {
        val userId = jwtTokenProvider.extractUserIdFromRefreshToken(refreshToken)
        val tokens = jwtTokenProvider.createTokens(userId)
        val user =
            refreshTokenService.validateAndRotate(
                userId = userId,
                currentRefreshToken = refreshToken,
                newRefreshToken = tokens.refreshToken,
                expiration = tokens.refreshTokenExpiration,
            )

        return TokenReissueResult(
            tokens = tokens,
            onboardingRequired = !user.isOnboardingCompleted,
        )
    }

    @Transactional
    fun logout(refreshToken: String) {
        val userId = jwtTokenProvider.extractUserIdFromRefreshToken(refreshToken)
        refreshTokenService.deleteIfMatches(userId, refreshToken)
    }
}
