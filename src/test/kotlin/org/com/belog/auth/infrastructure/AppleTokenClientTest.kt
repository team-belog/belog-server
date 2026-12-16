package org.com.belog.auth.infrastructure

import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.ECDSAVerifier
import com.nimbusds.jose.crypto.RSASSASigner
import com.nimbusds.jose.jwk.Curve
import com.nimbusds.jose.jwk.gen.ECKeyGenerator
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import org.com.belog.auth.code.AuthErrorCode
import org.com.belog.auth.config.AppleAuthProperties
import org.com.belog.auth.domain.AppleLoginPlatform
import org.com.belog.auth.domain.AppleUserInfo
import org.com.belog.global.error.BusinessException
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.mock.http.client.MockClientHttpRequest
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Base64
import java.util.Date
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AppleTokenClientTest {
    private val now = Instant.now().truncatedTo(ChronoUnit.SECONDS)
    private val properties =
        AppleAuthProperties(
            iosClientId = "example.belog.ios",
            webClientId = "example.belog.web",
            webRedirectUri = URI.create("https://api.example.com/api/v1/auth/apple/web/callback"),
            teamId = "team-id",
            keyId = "key-id",
            privateKeyBase64 = Base64.getEncoder().encodeToString(clientSecretKey.toECPrivateKey().encoded),
        )
    private val builder = RestClient.builder().baseUrl(ISSUER)
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val client =
        AppleTokenClient(
            builder.build(),
            NimbusJwtDecoder.withPublicKey(appleKey.toRSAPublicKey()).build(),
            properties,
            Clock.fixed(now, ZoneOffset.UTC),
        )

    @ParameterizedTest
    @EnumSource(AppleLoginPlatform::class)
    fun `플랫폼별 Apple 설정으로 코드를 교환하고 검증된 사용자 정보를 반환한다`(platform: AppleLoginPlatform) {
        val clientId = properties.clientId(platform)
        val idToken = signedToken(audience = clientId)
        server
            .expect(requestTo("$ISSUER/auth/token"))
            .andExpect(method(HttpMethod.POST))
            .andExpect { request ->
                val form =
                    (request as MockClientHttpRequest)
                        .bodyAsString
                        .split('&')
                        .associate { parameter ->
                            val (name, value) = parameter.split('=', limit = 2)
                            name to URLDecoder.decode(value, StandardCharsets.UTF_8)
                        }
                assertEquals("authorization_code", form["grant_type"])
                assertEquals("apple-code", form["code"])
                assertEquals(clientId, form["client_id"])
                val redirectUri = properties.webRedirectUri.toString().takeIf { platform == AppleLoginPlatform.WEB }
                assertEquals(redirectUri, form["redirect_uri"])

                val secret = SignedJWT.parse(form.getValue("client_secret"))
                assertTrue(secret.verify(ECDSAVerifier(clientSecretKey.toECPublicKey())))
                assertEquals(JWSAlgorithm.ES256, secret.header.algorithm)
                assertEquals(properties.keyId, secret.header.keyID)
                assertEquals(properties.teamId, secret.jwtClaimsSet.issuer)
                assertEquals(clientId, secret.jwtClaimsSet.subject)
                assertEquals(listOf(ISSUER), secret.jwtClaimsSet.audience)
                assertEquals(now.plusSeconds(300), secret.jwtClaimsSet.expirationTime.toInstant())
            }.andRespond(withSuccess("""{"id_token":"$idToken"}""", MediaType.APPLICATION_JSON))

        assertEquals(
            AppleUserInfo("apple-subject", "user@privaterelay.appleid.com"),
            client.exchangeAndVerify(platform, "apple-code", NONCE),
        )
        server.verify()
    }

    @ParameterizedTest
    @ValueSource(strings = ["invalid_grant", "invalid_client"])
    fun `만료되거나 재사용된 코드와 서버 인증 오류를 구분한다`(appleError: String) {
        val response =
            withBadRequest()
                .contentType(MediaType.APPLICATION_JSON)
                .body("""{"error":"$appleError"}""")
        server
            .expect(requestTo("$ISSUER/auth/token"))
            .andRespond(response)

        val exception =
            assertFailsWith<BusinessException> { client.exchangeAndVerify(AppleLoginPlatform.IOS, "apple-code", NONCE) }
        val expected =
            if (appleError == "invalid_grant") {
                AuthErrorCode.INVALID_APPLE_AUTHORIZATION_CODE
            } else {
                AuthErrorCode.APPLE_AUTH_SERVER_ERROR
            }

        assertEquals(expected, exception.errorCode)
        server.verify()
    }

    @ParameterizedTest
    @ValueSource(strings = ["issuer", "audience", "expiresAt", "subject", "nonce", "signature"])
    fun `Apple 서명이나 로그인 시도에 대응하는 클레임이 유효하지 않으면 거부한다`(invalidField: String) {
        val token =
            when (invalidField) {
                "issuer" -> signedToken(issuer = "https://other.example.com")
                "audience" -> signedToken(audience = properties.webClientId)
                "expiresAt" -> signedToken(expiresAt = now.minusSeconds(120))
                "subject" -> signedToken(subject = "")
                "nonce" -> signedToken(nonce = "other-nonce")
                "signature" -> signedToken(signer = RSASSASigner(otherKey))
                else -> error("Unknown field: $invalidField")
            }
        respondWithToken(token)

        val exception =
            assertFailsWith<BusinessException> { client.exchangeAndVerify(AppleLoginPlatform.IOS, "apple-code", NONCE) }

        assertEquals(AuthErrorCode.INVALID_APPLE_ID_TOKEN, exception.errorCode)
        server.verify()
    }

    @Test
    fun `이메일 클레임이 없는 토큰에서도 검증된 Apple 계정 식별자를 반환한다`() {
        respondWithToken(signedToken(includeEmail = false))

        assertEquals(
            AppleUserInfo("apple-subject", null),
            client.exchangeAndVerify(AppleLoginPlatform.IOS, "apple-code", NONCE),
        )
        server.verify()
    }

    private fun respondWithToken(token: String) {
        server
            .expect(requestTo("$ISSUER/auth/token"))
            .andRespond(withSuccess("""{"id_token":"$token"}""", MediaType.APPLICATION_JSON))
    }

    private fun signedToken(
        issuer: String = ISSUER,
        audience: String = properties.iosClientId,
        expiresAt: Instant = now.plusSeconds(300),
        subject: String = "apple-subject",
        nonce: String = NONCE,
        signer: RSASSASigner = RSASSASigner(appleKey),
        includeEmail: Boolean = true,
    ): String {
        val claims =
            JWTClaimsSet
                .Builder()
                .issuer(issuer)
                .audience(audience)
                .expirationTime(Date.from(expiresAt))
                .subject(subject)
                .claim("nonce", nonce)
        if (includeEmail) {
            claims.claim("email", "user@privaterelay.appleid.com").claim("email_verified", "true")
        }
        return SignedJWT(JWSHeader(JWSAlgorithm.RS256), claims.build()).apply { sign(signer) }.serialize()
    }

    companion object {
        private const val ISSUER = "https://appleid.apple.com"
        private const val NONCE = "apple-login-nonce"
        private val clientSecretKey = ECKeyGenerator(Curve.P_256).generate()
        private val appleKey = RSAKeyGenerator(2048).generate()
        private val otherKey = RSAKeyGenerator(2048).generate()
    }
}
