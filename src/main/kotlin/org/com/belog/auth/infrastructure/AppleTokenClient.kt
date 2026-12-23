package org.com.belog.auth.infrastructure

import com.fasterxml.jackson.annotation.JsonProperty
import com.nimbusds.jose.JOSEException
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.ECDSASigner
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import org.com.belog.auth.code.AuthErrorCode
import org.com.belog.auth.config.APPLE_ISSUER
import org.com.belog.auth.config.AppleAuthProperties
import org.com.belog.auth.domain.AppleLoginPlatform
import org.com.belog.auth.domain.AppleUserInfo
import org.com.belog.global.error.BusinessException
import org.com.belog.global.error.typeChain
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.jwt.JwtException
import org.springframework.util.LinkedMultiValueMap
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.RestClientResponseException
import java.security.KeyFactory
import java.security.interfaces.ECPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Clock
import java.time.Duration
import java.util.Base64
import java.util.Date

class AppleTokenClient(
    private val restClient: RestClient,
    private val jwtDecoder: JwtDecoder,
    private val properties: AppleAuthProperties,
    private val clock: Clock,
) {
    private val clientSecretSigner =
        ECDSASigner(
            KeyFactory
                .getInstance("EC")
                .generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(properties.privateKeyBase64))) as ECPrivateKey,
        ).also { signer ->
            require(JWSAlgorithm.ES256 in signer.supportedJWSAlgorithms()) { "Apple signing key must use P-256." }
        }

    fun exchangeAndVerify(
        platform: AppleLoginPlatform,
        authorizationCode: String,
        expectedNonce: String,
    ): AppleUserInfo {
        if (authorizationCode.isBlank()) {
            throw BusinessException(AuthErrorCode.INVALID_APPLE_AUTHORIZATION_CODE)
        }

        val clientId = properties.clientId(platform)
        val form =
            LinkedMultiValueMap<String, String>().apply {
                add("grant_type", "authorization_code")
                add("code", authorizationCode)
                add("client_id", clientId)
                add("client_secret", createClientSecret(clientId))
                if (platform == AppleLoginPlatform.WEB) {
                    add("redirect_uri", properties.webRedirectUri.toString())
                }
            }
        val idToken = requestIdToken(form)
        val jwt = decode(idToken)
        val subject = jwt.subject
        val expiresAt = jwt.expiresAt
        if (
            jwt.issuer?.toString() != APPLE_ISSUER ||
            jwt.audience != listOf(clientId) ||
            expiresAt == null ||
            !expiresAt.isAfter(clock.instant()) ||
            subject.isNullOrBlank() ||
            jwt.claims["nonce"] != expectedNonce
        ) {
            throw BusinessException(AuthErrorCode.INVALID_APPLE_ID_TOKEN)
        }

        return AppleUserInfo(providerUserId = subject, email = verifiedEmail(jwt))
    }

    private fun requestIdToken(form: LinkedMultiValueMap<String, String>): String =
        try {
            restClient
                .post()
                .uri("/auth/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .onStatus({ it.is3xxRedirection }) { _, response ->
                    log.warn("Apple token exchange returned a redirect: status={}", response.statusCode.value())
                    throw BusinessException(AuthErrorCode.APPLE_AUTH_SERVER_ERROR)
                }.body(AppleTokenResponse::class.java)
                ?.idToken
                ?.takeIf(String::isNotBlank)
                ?: run {
                    log.warn("Apple token response did not contain id_token")
                    throw BusinessException(AuthErrorCode.APPLE_AUTH_SERVER_ERROR)
                }
        } catch (exception: RestClientResponseException) {
            val appleError = appleError(exception)
            log.warn(
                "Apple token exchange rejected: status={}, error={}",
                exception.statusCode.value(),
                appleError?.takeIf(APPLE_ERROR_PATTERN::matches) ?: UNKNOWN_APPLE_ERROR,
            )
            val errorCode =
                if (exception.statusCode == HttpStatus.BAD_REQUEST && appleError == "invalid_grant") {
                    AuthErrorCode.INVALID_APPLE_AUTHORIZATION_CODE
                } else {
                    AuthErrorCode.APPLE_AUTH_SERVER_ERROR
                }
            throw BusinessException(errorCode, exception)
        } catch (exception: RestClientException) {
            log.warn("Apple token exchange could not be completed: cause={}", exception.typeChain())
            throw BusinessException(AuthErrorCode.APPLE_AUTH_SERVER_ERROR, exception)
        }

    private fun appleError(exception: RestClientResponseException): String? =
        try {
            exception.getResponseBodyAs(AppleErrorResponse::class.java)?.error
        } catch (_: RestClientException) {
            null
        }

    private fun decode(idToken: String): Jwt =
        try {
            jwtDecoder.decode(idToken)
        } catch (exception: RestClientException) {
            log.warn("Apple public key request failed: cause={}", exception.typeChain())
            throw BusinessException(AuthErrorCode.APPLE_AUTH_SERVER_ERROR, exception)
        } catch (exception: JwtException) {
            log.warn("Apple ID token could not be decoded: cause={}", exception.typeChain())
            val errorCode =
                if (generateSequence(exception.cause, Throwable::cause).any { it is RestClientException }) {
                    AuthErrorCode.APPLE_AUTH_SERVER_ERROR
                } else {
                    AuthErrorCode.INVALID_APPLE_ID_TOKEN
                }
            throw BusinessException(errorCode, exception)
        }

    private fun verifiedEmail(jwt: Jwt): String? {
        val verified = jwt.claims["email_verified"]
        return if (verified == true || verified == "true") {
            (jwt.claims["email"] as? String)?.takeIf(String::isNotBlank)
        } else {
            null
        }
    }

    private fun createClientSecret(clientId: String): String {
        val now = clock.instant()
        val claims =
            JWTClaimsSet
                .Builder()
                .issuer(properties.teamId)
                .subject(clientId)
                .audience(APPLE_ISSUER)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(CLIENT_SECRET_TTL)))
                .build()
        val jwt = SignedJWT(JWSHeader.Builder(JWSAlgorithm.ES256).keyID(properties.keyId).build(), claims)
        try {
            jwt.sign(clientSecretSigner)
        } catch (exception: JOSEException) {
            throw BusinessException(AuthErrorCode.APPLE_AUTH_SERVER_ERROR, exception)
        }
        return jwt.serialize()
    }

    private data class AppleTokenResponse(
        @field:JsonProperty("id_token")
        val idToken: String?,
    )

    private data class AppleErrorResponse(
        val error: String?,
    )

    companion object {
        private val CLIENT_SECRET_TTL = Duration.ofMinutes(5)
        private const val UNKNOWN_APPLE_ERROR = "unknown"
        private val APPLE_ERROR_PATTERN = Regex("[A-Za-z0-9_.-]{1,64}")
        private val log = LoggerFactory.getLogger(AppleTokenClient::class.java)
    }
}
