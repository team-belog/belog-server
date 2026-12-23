package org.com.belog.user.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties(prefix = "user.signup-notification.slack")
class SignupSlackProperties(
    val webhookUrl: String,
    val connectionTimeout: Duration,
    val readTimeout: Duration,
) {
    init {
        require(connectionTimeout.isPositive) { "Slack 연결 제한 시간은 0보다 커야 합니다." }
        require(readTimeout.isPositive) { "Slack 응답 제한 시간은 0보다 커야 합니다." }
    }
}
