package org.com.belog.auth.service

import org.com.belog.auth.domain.AppleUserInfo
import org.com.belog.auth.domain.GoogleUserInfo
import org.com.belog.auth.domain.SocialLoginResult
import org.com.belog.auth.infrastructure.JwtTokenProvider
import org.com.belog.user.domain.SocialProvider
import org.com.belog.user.service.UserService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class LoginTransactionService(
    private val userService: UserService,
    private val jwtTokenProvider: JwtTokenProvider,
    private val refreshTokenService: RefreshTokenService,
) {
    @Transactional
    fun login(googleUserInfo: GoogleUserInfo): SocialLoginResult =
        login(
            provider = SocialProvider.GOOGLE,
            providerUserId = googleUserInfo.providerUserId,
            email = googleUserInfo.email,
            socialProfileImageUrl = googleUserInfo.profileImageUrl,
        )

    @Transactional
    fun login(appleUserInfo: AppleUserInfo): SocialLoginResult =
        login(
            provider = SocialProvider.APPLE,
            providerUserId = appleUserInfo.providerUserId,
            email = appleUserInfo.email,
            socialProfileImageUrl = null,
        )

    private fun login(
        provider: SocialProvider,
        providerUserId: String,
        email: String?,
        socialProfileImageUrl: String?,
    ): SocialLoginResult {
        val socialUser =
            userService.findOrCreateSocialUser(
                provider = provider,
                providerUserId = providerUserId,
                email = email,
                socialProfileImageUrl = socialProfileImageUrl,
            )
        val tokens = jwtTokenProvider.createTokens(socialUser.userId)
        refreshTokenService.saveOrUpdate(
            userId = socialUser.userId,
            refreshToken = tokens.refreshToken,
            expiration = tokens.refreshTokenExpiration,
        )

        return SocialLoginResult(
            tokens = tokens,
            onboardingRequired = socialUser.onboardingRequired,
            socialProfileImageUrl = socialUser.socialProfileImageUrl,
        )
    }
}
