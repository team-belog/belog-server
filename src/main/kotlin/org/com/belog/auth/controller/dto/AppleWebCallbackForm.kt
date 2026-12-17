package org.com.belog.auth.controller.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "Apple 웹 로그인 콜백 폼. 성공 시 code, 취소 시 error를 전달합니다.")
data class AppleWebCallbackForm(
    @field:Schema(description = "Apple 인증 요청에 보낸 로그인 시도 ID")
    val state: String?,
    @field:Schema(description = "Apple에서 발급한 일회용 인가 코드")
    val code: String?,
    @field:Schema(description = "Apple에서 반환한 승인 오류", example = "user_cancelled_authorize")
    val error: String?,
)
