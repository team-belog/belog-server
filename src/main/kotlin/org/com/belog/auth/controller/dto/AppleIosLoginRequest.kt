package org.com.belog.auth.controller.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

@Schema(description = "iOS 네이티브 Apple 로그인 요청")
data class AppleIosLoginRequest(
    @field:NotBlank(message = "Apple 로그인 시도 ID는 필수입니다.")
    @field:Size(max = 43)
    @field:Schema(description = "iOS Apple 로그인 시작 API에서 받은 일회용 시도 ID")
    val attemptId: String,
    @field:NotBlank(message = "Apple 인가 코드는 필수입니다.")
    @field:Size(max = 4096)
    @field:Schema(description = "AuthenticationServices에서 받은 일회용 인가 코드를 UTF-8로 변환한 문자열")
    val authorizationCode: String,
)
