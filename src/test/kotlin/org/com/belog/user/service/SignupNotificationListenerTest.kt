package org.com.belog.user.service

import org.com.belog.user.config.SignupSlackProperties
import org.com.belog.user.domain.SocialProvider
import org.com.belog.user.infrastructure.SignupSlackClient
import org.com.belog.user.repository.UserRepository
import org.com.belog.user.service.event.UserSignedUpEvent
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions
import org.springframework.web.client.RestClient
import java.time.Duration
import java.time.Instant

class SignupNotificationListenerTest {
    private val restClient = mock(RestClient::class.java)
    private val userRepository = mock(UserRepository::class.java)

    @Test
    fun `가입 알림이 비활성 상태면 사용자 수를 집계하지 않고 전송하지 않는다`() {
        val properties =
            SignupSlackProperties(
                webhookUrl = "",
                connectionTimeout = Duration.ofSeconds(2),
                readTimeout = Duration.ofSeconds(3),
            )
        val listener = SignupNotificationListener(SignupSlackClient(restClient, properties), userRepository)

        listener.notifySignup(
            UserSignedUpEvent(
                userId = 123L,
                provider = SocialProvider.GOOGLE,
                signedUpAt = Instant.parse("2026-12-23T05:30:00Z"),
            ),
        )

        verifyNoInteractions(userRepository, restClient)
    }
}
