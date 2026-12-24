package org.com.belog.user.infrastructure

import org.com.belog.global.time.BUSINESS_TIME_ZONE
import org.com.belog.user.config.SignupSlackConfig
import org.com.belog.user.config.SignupSlackProperties
import org.com.belog.user.domain.SocialProvider
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.RestClientResponseException
import java.net.URI
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Component
class SignupSlackClient(
    @Qualifier(SignupSlackConfig.SIGNUP_SLACK_REST_CLIENT) private val restClient: RestClient,
    private val properties: SignupSlackProperties,
) {
    val isEnabled: Boolean = properties.webhookUrl.startsWith(HTTPS_PREFIX, ignoreCase = true)

    init {
        if (properties.webhookUrl.isNotBlank() && !isEnabled) {
            log.warn("가입 알림 Webhook URL이 HTTPS가 아니어서 알림을 보내지 않습니다.")
        }
    }

    fun send(
        userId: Long,
        provider: SocialProvider,
        signedUpAt: Instant,
        totalUserCount: Long?,
    ) {
        if (!isEnabled) {
            return
        }

        try {
            restClient
                .post()
                // 문자열로 넘기면 Webhook 경로가 HTTP 클라이언트 메트릭의 uri 태그에 남는다.
                .uri(URI.create(properties.webhookUrl))
                .contentType(MediaType.APPLICATION_JSON)
                .body(SlackMessage(createText(userId, provider, signedUpAt, totalUserCount)))
                .retrieve()
                .toBodilessEntity()
        } catch (exception: RestClientException) {
            warnFailure(userId, exception)
        } catch (exception: IllegalArgumentException) {
            warnFailure(userId, exception)
        }
    }

    private fun createText(
        userId: Long,
        provider: SocialProvider,
        signedUpAt: Instant,
        totalUserCount: Long?,
    ): String =
        listOfNotNull(
            "🎉 새 사용자가 가입했습니다",
            "가입 경로: ${provider.displayName()}",
            "사용자 ID: $userId",
            "가입 시각: ${SIGNED_UP_AT_FORMATTER.format(signedUpAt)}",
            totalUserCount?.let { count -> "현재 전체 사용자: ${count}명" },
        ).joinToString("\n")

    private fun SocialProvider.displayName(): String =
        when (this) {
            SocialProvider.GOOGLE -> "Google"
            SocialProvider.APPLE -> "Apple"
        }

    // 예외 메시지에 Webhook URL이 포함될 수 있어 예외 객체와 메시지는 기록하지 않는다.
    private fun warnFailure(
        userId: Long,
        exception: Exception,
    ) {
        log.warn(
            "가입 알림 Slack 전송에 실패했습니다. userId={}, status={}, exception={}, cause={}",
            userId,
            (exception as? RestClientResponseException)?.statusCode?.value(),
            exception.javaClass.simpleName,
            exception.cause?.javaClass?.simpleName,
        )
    }

    companion object {
        private val log = LoggerFactory.getLogger(SignupSlackClient::class.java)
        private const val HTTPS_PREFIX = "https://"
        private val SIGNED_UP_AT_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.of(BUSINESS_TIME_ZONE))
    }
}

private data class SlackMessage(
    val text: String,
)
