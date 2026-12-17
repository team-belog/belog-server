package org.com.belog.auth.controller.swagger

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.headers.Header
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.security.SecurityRequirements
import io.swagger.v3.oas.annotations.tags.Tag
import org.com.belog.auth.controller.dto.AppleIosLoginRequest
import org.com.belog.auth.controller.dto.AppleIosLoginResponse
import org.com.belog.auth.controller.dto.AppleLoginAttemptResponse
import org.com.belog.global.openapi.CommonOpenApiResponse
import org.com.belog.global.response.CommonResponse
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity

@Tag(name = "Auth", description = "인증 관련 API")
interface AppleIosAuthSwagger {
    @Operation(
        summary = "iOS Apple 로그인 시작",
        description = "5분 동안 유효한 일회용 로그인 시도 ID와 Apple 인증 요청에 사용할 nonce를 생성합니다.",
    )
    @ApiResponse(responseCode = "201", description = "Apple 로그인 시도 생성 성공", useReturnTypeSchema = true)
    @SecurityRequirements
    fun startIosLogin(): ResponseEntity<CommonResponse<AppleLoginAttemptResponse>>

    @Operation(
        summary = "iOS Apple 로그인",
        description = "iOS 로그인 시도와 Apple 인가 코드를 검증하고 BELOG Access Token과 Refresh Token 쿠키를 발급합니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "Apple 로그인 성공",
                useReturnTypeSchema = true,
                headers = [
                    Header(name = "Set-Cookie", description = "HttpOnly Refresh Token 쿠키", schema = Schema(type = "string")),
                ],
            ),
            ApiResponse(
                responseCode = "400",
                description = "잘못된 요청 또는 가입에 필요한 이메일 누락",
                content = [Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = Schema(implementation = CommonResponse::class))],
            ),
            ApiResponse(
                responseCode = "401",
                description = "유효하지 않거나 만료된 로그인 시도, Apple 인가 코드 또는 ID Token",
                content = [Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = Schema(implementation = CommonResponse::class))],
            ),
            ApiResponse(responseCode = "415", ref = CommonOpenApiResponse.UNSUPPORTED_MEDIA_TYPE),
            ApiResponse(
                responseCode = "502",
                description = "Apple 인증 서버 통신 또는 응답 오류",
                content = [Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = Schema(implementation = CommonResponse::class))],
            ),
        ],
    )
    @SecurityRequirements
    fun loginWithAppleIos(request: AppleIosLoginRequest): ResponseEntity<CommonResponse<AppleIosLoginResponse>>
}
