package org.com.belog.user.infrastructure

import org.com.belog.user.config.SignupSlackProperties
import org.com.belog.user.domain.SocialProvider
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.http.HttpMethod
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withException
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import java.io.IOException
import java.time.Duration
import java.time.Instant
import kotlin.test.assertContains
import kotlin.test.assertFalse

@ExtendWith(OutputCaptureExtension::class)
class SignupSlackClientTest {
    private val restClientBuilder = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(restClientBuilder).build()

    @Test
    fun `가입 정보와 전체 사용자 수를 줄바꿈해 Slack으로 전송한다`() {
        server
            .expect(requestTo(WEBHOOK_URL))
            .andExpect(method(HttpMethod.POST))
            .andExpect(
                jsonPath("$.text")
                    .value("$MESSAGE_WITHOUT_TOTAL\n현재 전체 사용자: 87명"),
            ).andRespond(withSuccess())

        send(WEBHOOK_URL)

        server.verify()
    }

    @Test
    fun `전체 사용자 수가 없으면 해당 줄만 빼고 전송한다`() {
        server
            .expect(requestTo(WEBHOOK_URL))
            .andExpect(jsonPath("$.text").value(MESSAGE_WITHOUT_TOTAL))
            .andRespond(withSuccess())

        send(WEBHOOK_URL, totalUserCount = null)

        server.verify()
    }

    @Test
    fun `전송에 실패하면 예외를 전파하지 않고 Webhook URL 없이 로그를 남긴다`(output: CapturedOutput) {
        server.expect(requestTo(WEBHOOK_URL)).andRespond(withException(IOException("connection failed")))

        send(WEBHOOK_URL)

        server.verify()
        assertContains(output.all, "가입 알림 Slack 전송에 실패했습니다. userId=123")
        assertFalse(output.all.contains(WEBHOOK_URL))
    }

    @Test
    fun `Webhook URL이 없으면 전송하지 않는다`(output: CapturedOutput) {
        send("")

        server.verify()
        assertFalse(output.all.contains("가입 알림 Slack 전송에 실패했습니다"))
    }

    @Test
    fun `Webhook URL이 HTTPS가 아니면 전송하지 않고 URL 없이 로그를 남긴다`(output: CapturedOutput) {
        val insecureUrl = "http://slack.example/services/test-secret"

        send(insecureUrl)

        server.verify()
        assertContains(output.all, "가입 알림 Webhook URL이 HTTPS가 아니어서 전송하지 않습니다. userId=123")
        assertFalse(output.all.contains(insecureUrl))
    }

    private fun send(
        webhookUrl: String,
        totalUserCount: Long? = 87L,
    ) {
        SignupSlackClient(
            restClientBuilder.build(),
            SignupSlackProperties(
                webhookUrl = webhookUrl,
                connectionTimeout = Duration.ofSeconds(2),
                readTimeout = Duration.ofSeconds(3),
            ),
        ).send(
            userId = 123L,
            provider = SocialProvider.GOOGLE,
            signedUpAt = Instant.parse("2026-12-23T05:30:00Z"),
            totalUserCount = totalUserCount,
        )
    }

    companion object {
        private const val WEBHOOK_URL = "https://slack.example/services/test-secret"
        private const val MESSAGE_WITHOUT_TOTAL =
            "🎉 새 사용자가 가입했습니다\n가입 경로: Google\n사용자 ID: 123\n가입 시각: 2026-12-23 14:30"
    }
}
