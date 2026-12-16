package org.com.belog.auth.domain

enum class AppleLoginPlatform {
    IOS,
    WEB,
}

data class AppleLoginAttempt(
    val id: String,
    val nonce: String,
)
