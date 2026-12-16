package org.com.belog.auth.service

import org.com.belog.auth.code.AuthErrorCode
import org.com.belog.auth.domain.AppleLoginPlatform
import org.com.belog.auth.domain.AppleUserInfo
import org.com.belog.auth.domain.AuthTokens
import org.com.belog.auth.domain.SocialLoginResult
import org.com.belog.auth.infrastructure.AppleTokenClient
import org.com.belog.auth.repository.AppleLoginAttemptStore
import org.com.belog.global.error.BusinessException
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AppleAuthenticationServiceTest {
    private val attemptStore = mock(AppleLoginAttemptStore::class.java)
    private val tokenClient = mock(AppleTokenClient::class.java)
    private val loginTransactionService = mock(LoginTransactionService::class.java)
    private val service = AppleAuthenticationService(attemptStore, tokenClient, loginTransactionService)
    private val platform = AppleLoginPlatform.IOS

    @Test
    fun `검증된 Apple 사용자로 서비스 토큰을 발급한다`() {
        val appleUser = AppleUserInfo(providerUserId = "apple-subject", email = null)
        val tokens = AuthTokens("access-token", "refresh-token", Duration.ofMinutes(30), Duration.ofDays(14))
        val login = SocialLoginResult(tokens = tokens, onboardingRequired = true)
        `when`(attemptStore.consume("attempt-id", platform)).thenReturn("nonce")
        `when`(tokenClient.exchangeAndVerify(platform, "apple-code", "nonce")).thenReturn(appleUser)
        `when`(loginTransactionService.login(appleUser)).thenReturn(login)

        assertEquals(login, service.login(platform, "attempt-id", "apple-code"))
    }

    @Test
    fun `Apple 인증 검증이 실패하면 계정 조회와 토큰 발급을 시작하지 않는다`() {
        `when`(attemptStore.consume("attempt-id", platform)).thenReturn("nonce")
        `when`(tokenClient.exchangeAndVerify(platform, "apple-code", "nonce"))
            .thenThrow(BusinessException(AuthErrorCode.INVALID_APPLE_ID_TOKEN))

        val exception = assertFailsWith<BusinessException> { service.login(platform, "attempt-id", "apple-code") }

        assertEquals(AuthErrorCode.INVALID_APPLE_ID_TOKEN, exception.errorCode)
        verifyNoInteractions(loginTransactionService)
    }
}
