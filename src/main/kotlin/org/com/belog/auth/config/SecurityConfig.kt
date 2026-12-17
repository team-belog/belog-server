package org.com.belog.auth.config

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver
import org.springframework.security.web.SecurityFilterChain

@Configuration
class SecurityConfig {
    @Bean
    fun securityFilterChain(
        http: HttpSecurity,
        @Qualifier(JwtTokenConfig.ACCESS_TOKEN_JWT_DECODER) accessTokenJwtDecoder: JwtDecoder,
        bearerAuthenticationEntryPoint: BearerAuthenticationEntryPoint,
        bearerTokenResolver: BearerTokenResolver,
    ): SecurityFilterChain =
        http
            .csrf { csrf -> csrf.disable() }
            .cors { }
            .sessionManagement { session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .authorizeHttpRequests { requests ->
                requests
                    .requestMatchers(HttpMethod.POST, *APPLE_LOGIN_PATHS)
                    .permitAll()
                    .requestMatchers(
                        "/api/v1/auth/google",
                        "/api/v1/auth/refresh",
                        "/api/v1/auth/logout",
                        "/actuator/health",
                        "/actuator/prometheus",
                        "/v3/api-docs/**",
                        "/swagger-ui/**",
                        "/swagger-ui.html",
                    ).permitAll()
                    .anyRequest()
                    .authenticated()
            }.exceptionHandling { exceptions ->
                exceptions.authenticationEntryPoint(bearerAuthenticationEntryPoint)
            }.oauth2ResourceServer { resourceServer ->
                resourceServer
                    .authenticationEntryPoint(bearerAuthenticationEntryPoint)
                    .bearerTokenResolver(bearerTokenResolver)
                    .jwt { jwt -> jwt.decoder(accessTokenJwtDecoder) }
            }.build()

    @Bean
    fun bearerTokenResolver(): BearerTokenResolver {
        val delegate = DefaultBearerTokenResolver()

        return BearerTokenResolver { request ->
            val requestPath = request.requestURI.removePrefix(request.contextPath)

            if (requestPath == LOGOUT_PATH || (request.method == HttpMethod.POST.name() && requestPath in APPLE_LOGIN_PATHS)) {
                null
            } else {
                delegate.resolve(request)
            }
        }
    }

    companion object {
        private const val LOGOUT_PATH = "/api/v1/auth/logout"
        private val APPLE_LOGIN_PATHS =
            arrayOf(
                "/api/v1/auth/apple/ios/start",
                "/api/v1/auth/apple/ios",
                APPLE_WEB_START_PATH,
                APPLE_WEB_CALLBACK_PATH,
            )
    }
}

internal const val APPLE_WEB_START_PATH = "/api/v1/auth/apple/web/start"
internal const val APPLE_WEB_CALLBACK_PATH = "/api/v1/auth/apple/web/callback"
