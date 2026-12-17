package org.com.belog.auth.controller.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "Apple 로그인 시도")
data class AppleLoginAttemptResponse(
    @field:Schema(description = "5분 동안 유효한 일회용 로그인 시도 ID")
    val attemptId: String,
    @field:Schema(description = "Apple 인증 요청의 nonce에 전달할 값")
    val nonce: String,
)
