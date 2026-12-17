package org.com.belog.auth.domain

data class SocialLoginResult(
    val tokens: AuthTokens,
    val onboardingRequired: Boolean,
    val socialProfileImageUrl: String? = null,
)
