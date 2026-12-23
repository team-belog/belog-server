package org.com.belog.user.service

import org.com.belog.user.config.SignupSlackConfig
import org.com.belog.user.infrastructure.SignupSlackClient
import org.com.belog.user.service.event.UserSignedUpEvent
import org.springframework.scheduling.annotation.Async
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener

@Component
class SignupNotificationListener(
    private val signupSlackClient: SignupSlackClient,
) {
    @Async(SignupSlackConfig.SIGNUP_SLACK_EXECUTOR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun notifySignup(event: UserSignedUpEvent) {
        signupSlackClient.send(
            userId = event.userId,
            provider = event.provider,
            signedUpAt = event.signedUpAt,
        )
    }
}
