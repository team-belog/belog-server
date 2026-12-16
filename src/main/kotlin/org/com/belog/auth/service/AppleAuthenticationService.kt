package org.com.belog.auth.service

import org.com.belog.auth.domain.AppleLoginAttempt
import org.com.belog.auth.domain.AppleLoginPlatform
import org.com.belog.auth.domain.SocialLoginResult
import org.com.belog.auth.infrastructure.AppleTokenClient
import org.com.belog.auth.repository.AppleLoginAttemptRepository
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AppleAuthenticationService(
    private val attemptRepository: AppleLoginAttemptRepository,
    private val tokenClient: AppleTokenClient,
    private val loginTransactionService: LoginTransactionService,
) {
    fun start(platform: AppleLoginPlatform): AppleLoginAttempt = attemptRepository.create(platform)

    fun cancel(
        platform: AppleLoginPlatform,
        attemptId: String,
    ) {
        attemptRepository.consume(attemptId, platform)
    }

    fun login(
        platform: AppleLoginPlatform,
        attemptId: String,
        authorizationCode: String,
    ): SocialLoginResult {
        val nonce = attemptRepository.consume(attemptId, platform)
        val appleUserInfo = tokenClient.exchangeAndVerify(platform, authorizationCode, nonce)
        return loginTransactionService.login(appleUserInfo)
    }
}
