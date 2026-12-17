package org.com.belog.auth.code

import org.com.belog.global.response.code.ErrorCode
import org.springframework.http.HttpStatus

enum class AuthErrorCode(
    override val status: HttpStatus,
    override val code: String,
    override val message: String,
) : ErrorCode {
    INVALID_GOOGLE_ID_TOKEN(HttpStatus.UNAUTHORIZED, "AUTH-E001", "유효하지 않은 Google 인증 정보입니다."),
    INVALID_GOOGLE_AUTHORIZATION_CODE(HttpStatus.UNAUTHORIZED, "AUTH-E002", "유효하지 않은 Google 인가 코드입니다."),
    GOOGLE_AUTH_SERVER_ERROR(HttpStatus.BAD_GATEWAY, "AUTH-E003", "Google 인증 서버와 통신할 수 없습니다."),
    INVALID_GOOGLE_REDIRECT_URI(HttpStatus.BAD_REQUEST, "AUTH-E004", "허용되지 않은 Google 리디렉션 URI입니다."),
    INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "AUTH-E005", "유효하지 않거나 만료된 Refresh Token입니다."),
    INVALID_REQUEST_ORIGIN(HttpStatus.FORBIDDEN, "AUTH-E006", "허용되지 않은 요청 출처입니다."),
    INVALID_APPLE_LOGIN_ATTEMPT(HttpStatus.UNAUTHORIZED, "AUTH-E007", "유효하지 않거나 만료된 Apple 로그인 요청입니다."),
    INVALID_APPLE_AUTHORIZATION_CODE(HttpStatus.UNAUTHORIZED, "AUTH-E008", "유효하지 않은 Apple 인가 코드입니다."),
    INVALID_APPLE_ID_TOKEN(HttpStatus.UNAUTHORIZED, "AUTH-E009", "유효하지 않은 Apple 인증 정보입니다."),
    APPLE_AUTH_SERVER_ERROR(HttpStatus.BAD_GATEWAY, "AUTH-E010", "Apple 인증 서버에서 정상 응답을 받지 못했습니다."),
}
