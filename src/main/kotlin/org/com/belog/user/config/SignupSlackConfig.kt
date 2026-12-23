package org.com.belog.user.config

import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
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

    // 기본 후보에서 제외해 Spring Boot의 applicationTaskExecutor 자동 구성을 유지한다.
    @Bean(SIGNUP_SLACK_EXECUTOR, defaultCandidate = false)
    fun signupSlackExecutor(): ThreadPoolTaskExecutor =
        ThreadPoolTaskExecutor().apply {
            corePoolSize = 1
            maxPoolSize = 1
            queueCapacity = QUEUE_CAPACITY
            setThreadNamePrefix("signup-slack-")
            setRejectedExecutionHandler { _, _ ->
                log.warn("가입 알림 대기열이 가득 찼거나 종료 중이어서 알림을 보내지 않습니다.")
            }
            setWaitForTasksToCompleteOnShutdown(true)
            setAwaitTerminationSeconds(SHUTDOWN_AWAIT_SECONDS)
        }

    companion object {
        private val log = LoggerFactory.getLogger(SignupSlackConfig::class.java)
        private const val QUEUE_CAPACITY = 100
        private const val SHUTDOWN_AWAIT_SECONDS = 5
        const val SIGNUP_SLACK_EXECUTOR = "signupSlackExecutor"
        const val SIGNUP_SLACK_REST_CLIENT = "signupSlackRestClient"
    }
}
