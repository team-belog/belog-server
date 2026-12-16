package org.com.belog.auth.service

import org.com.belog.auth.domain.AppleLoginAttempt
import org.com.belog.auth.domain.AppleLoginPlatform
import org.com.belog.auth.domain.AppleUserInfo
import org.com.belog.auth.infrastructure.AppleTokenClient
import org.com.belog.auth.repository.AppleLoginAttemptStore

class AppleAuthenticationService(
    private val attemptStore: AppleLoginAttemptStore,
    private val tokenClient: AppleTokenClient,
) {
    fun start(platform: AppleLoginPlatform): AppleLoginAttempt = attemptStore.create(platform)

    fun authenticate(
        platform: AppleLoginPlatform,
        attemptId: String,
        authorizationCode: String,
    ): AppleUserInfo {
        val nonce = attemptStore.consume(attemptId, platform)
        return tokenClient.exchangeAndVerify(platform, authorizationCode, nonce)
    }
}
