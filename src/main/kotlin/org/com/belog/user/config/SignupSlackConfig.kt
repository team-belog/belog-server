package org.com.belog.user.config

import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.web.client.RestClient

@Configuration
@EnableConfigurationProperties(SignupSlackProperties::class)
class SignupSlackConfig {
    @Bean(SIGNUP_SLACK_REST_CLIENT)
    fun signupSlackRestClient(
        builder: RestClient.Builder,
        properties: SignupSlackProperties,
    ): RestClient =
        builder
            .requestFactory(
                SimpleClientHttpRequestFactory().apply {
                    setConnectTimeout(properties.connectionTimeout)
                    setReadTimeout(properties.readTimeout)
                },
            ).build()

    companion object {
        const val SIGNUP_SLACK_REST_CLIENT = "signupSlackRestClient"
    }
}
