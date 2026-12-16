package org.com.belog.auth.domain

import java.time.Duration

enum class AppleLoginPlatform {
    IOS,
    WEB,
}

data class AppleLoginAttempt(
    val id: String,
    val nonce: String,
) {
    companion object {
        internal val TTL: Duration = Duration.ofMinutes(5)
    }
}
