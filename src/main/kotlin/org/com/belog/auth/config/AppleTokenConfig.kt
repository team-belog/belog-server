package org.com.belog.auth.config

import org.com.belog.auth.infrastructure.AppleTokenClient
import org.com.belog.auth.repository.AppleLoginAttemptRepository
import org.com.belog.auth.service.AppleAuthenticationService
import org.com.belog.auth.service.LoginTransactionService
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestTemplate
import java.net.http.HttpClient
import java.time.Clock
import java.time.Duration

@Configuration
@ConditionalOnProperty(prefix = "auth.apple", name = ["enabled"], havingValue = "true")
@EnableConfigurationProperties(AppleAuthProperties::class)
class AppleTokenConfig {
    @Bean
    fun appleTokenClient(
        builder: RestClient.Builder,
        properties: AppleAuthProperties,
        clock: Clock,
    ): AppleTokenClient {
        val httpClient =
            HttpClient
                .newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build()
        val requestFactory =
            JdkClientHttpRequestFactory(httpClient).apply { setReadTimeout(Duration.ofSeconds(5)) }
        val restClient = builder.baseUrl(APPLE_ISSUER).requestFactory(requestFactory).build()
        val jwtDecoder =
            NimbusJwtDecoder
                .withJwkSetUri("$APPLE_ISSUER/auth/keys")
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .restOperations(RestTemplate(requestFactory))
                .build()

        return AppleTokenClient(restClient, jwtDecoder, properties, clock)
    }

    @Bean
    fun appleLoginAttemptRepository(
        jdbcClient: JdbcClient,
        clock: Clock,
    ): AppleLoginAttemptRepository = AppleLoginAttemptRepository(jdbcClient, clock)

    @Bean
    fun appleAuthenticationService(
        attemptRepository: AppleLoginAttemptRepository,
        tokenClient: AppleTokenClient,
        loginTransactionService: LoginTransactionService,
    ): AppleAuthenticationService = AppleAuthenticationService(attemptRepository, tokenClient, loginTransactionService)
}

internal const val APPLE_ISSUER = "https://appleid.apple.com"
