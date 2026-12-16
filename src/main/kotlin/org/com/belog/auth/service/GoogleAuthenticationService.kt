package org.com.belog.auth.service

import org.com.belog.auth.domain.SocialLoginResult
import org.com.belog.auth.infrastructure.GoogleAuthorizationCodeClient
import org.com.belog.auth.infrastructure.GoogleIdTokenVerifier
import org.springframework.stereotype.Service

@Service
class GoogleAuthenticationService(
    private val googleAuthorizationCodeClient: GoogleAuthorizationCodeClient,
    private val googleIdTokenVerifier: GoogleIdTokenVerifier,
    private val loginTransactionService: LoginTransactionService,
) {
    fun login(
        authorizationCode: String,
        redirectUri: String,
    ): SocialLoginResult {
        val idToken = googleAuthorizationCodeClient.exchangeForIdToken(authorizationCode, redirectUri)
        val googleUserInfo = googleIdTokenVerifier.verify(idToken)

        return loginTransactionService.login(googleUserInfo)
    }
}
