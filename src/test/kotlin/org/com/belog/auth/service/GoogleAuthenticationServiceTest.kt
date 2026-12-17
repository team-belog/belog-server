package org.com.belog.auth.service

import org.com.belog.auth.domain.AuthTokens
import org.com.belog.auth.domain.GoogleUserInfo
import org.com.belog.auth.domain.SocialLoginResult
import org.com.belog.auth.infrastructure.GoogleAuthorizationCodeClient
import org.com.belog.auth.infrastructure.GoogleIdTokenVerifier
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.time.Duration
import kotlin.test.assertEquals

class GoogleAuthenticationServiceTest {
    private val googleAuthorizationCodeClient = mock(GoogleAuthorizationCodeClient::class.java)
    private val googleIdTokenVerifier = mock(GoogleIdTokenVerifier::class.java)
    private val loginTransactionService = mock(LoginTransactionService::class.java)
    private val googleAuthenticationService =
        GoogleAuthenticationService(googleAuthorizationCodeClient, googleIdTokenVerifier, loginTransactionService)

    @Test
    fun `검증된 Google 사용자로 서비스 토큰을 발급한다`() {
        val authorizationCode = "google-authorization-code"
        val redirectUri = "http://localhost:3000/oauth/google/callback"
        val googleUserInfo = GoogleUserInfo(providerUserId = "google-subject", email = "user@example.com")
        val tokens = AuthTokens("access-token", "refresh-token", Duration.ofMinutes(30), Duration.ofDays(14))
        val loginResult = SocialLoginResult(tokens = tokens, onboardingRequired = true)
        `when`(googleAuthorizationCodeClient.exchangeForIdToken(authorizationCode, redirectUri)).thenReturn("google-id-token")
        `when`(googleIdTokenVerifier.verify("google-id-token")).thenReturn(googleUserInfo)
        `when`(loginTransactionService.login(googleUserInfo)).thenReturn(loginResult)

        assertEquals(loginResult, googleAuthenticationService.login(authorizationCode, redirectUri))
    }
}
