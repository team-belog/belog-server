package org.com.belog.user.service

import org.com.belog.user.config.SignupSlackConfig
import org.com.belog.user.infrastructure.SignupSlackClient
import org.com.belog.user.repository.UserRepository
import org.com.belog.user.service.event.UserSignedUpEvent
import org.slf4j.LoggerFactory
import org.springframework.dao.DataAccessException
import org.springframework.scheduling.annotation.Async
import org.springframework.stereotype.Component
import org.springframework.transaction.TransactionException
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener

@Component
class SignupNotificationListener(
    private val signupSlackClient: SignupSlackClient,
    private val userRepository: UserRepository,
) {
    @Async(SignupSlackConfig.SIGNUP_SLACK_EXECUTOR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun notifySignup(event: UserSignedUpEvent) {
        if (!signupSlackClient.isEnabled) {
            return
        }

        signupSlackClient.send(
            userId = event.userId,
            provider = event.provider,
            signedUpAt = event.signedUpAt,
            totalUserCount = countTotalUsers(),
        )
    }

    private fun countTotalUsers(): Long? =
        try {
            userRepository.countActiveOnboardedUsers()
        } catch (exception: DataAccessException) {
            warnCountFailure(exception)
            null
        } catch (exception: TransactionException) {
            warnCountFailure(exception)
            null
        }

    private fun warnCountFailure(exception: Exception) {
        log.warn("전체 사용자 수를 조회하지 못해 가입 알림에서 제외합니다.", exception)
    }

    companion object {
        private val log = LoggerFactory.getLogger(SignupNotificationListener::class.java)
    }
}
