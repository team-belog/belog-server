package org.com.belog.auth.service

import org.com.belog.auth.code.AuthErrorCode
import org.com.belog.auth.domain.AppleLoginPlatform
import org.com.belog.auth.infrastructure.AppleTokenClient
import org.com.belog.auth.repository.AppleLoginAttemptRepository
import org.com.belog.global.error.BusinessException
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AppleAuthenticationServiceTest {
    private val attemptRepository = mock(AppleLoginAttemptRepository::class.java)
    private val tokenClient = mock(AppleTokenClient::class.java)
    private val loginTransactionService = mock(LoginTransactionService::class.java)
    private val service = AppleAuthenticationService(attemptRepository, tokenClient, loginTransactionService)
    private val platform = AppleLoginPlatform.IOS

    @Test
    fun `Apple 인증 검증이 실패하면 계정 조회와 토큰 발급을 시작하지 않는다`() {
        `when`(attemptRepository.consume("attempt-id", platform)).thenReturn("nonce")
        `when`(tokenClient.exchangeAndVerify(platform, "apple-code", "nonce"))
            .thenThrow(BusinessException(AuthErrorCode.INVALID_APPLE_ID_TOKEN))

        val exception = assertFailsWith<BusinessException> { service.login(platform, "attempt-id", "apple-code") }

        assertEquals(AuthErrorCode.INVALID_APPLE_ID_TOKEN, exception.errorCode)
        verifyNoInteractions(loginTransactionService)
    }
}
