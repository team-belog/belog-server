package org.com.belog.auth.controller.swagger

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.headers.Header
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.parameters.RequestBody
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.security.SecurityRequirements
import io.swagger.v3.oas.annotations.tags.Tag
import org.com.belog.auth.controller.dto.AppleWebCallbackForm
import org.com.belog.global.openapi.CommonOpenApiResponse
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity

@Tag(name = "Auth", description = "인증 관련 API")
interface AppleWebAuthSwagger {
    @Operation(
        summary = "웹 Apple 로그인 시작",
        description = "브라우저에서 HTML form으로 POST하면 Apple 인증 페이지로 이동합니다.",
    )
    @ApiResponse(
        responseCode = "303",
        description = "Apple 인증 페이지로 이동",
        headers = [
            Header(name = "Location", description = "Apple 인증 URL", schema = Schema(type = "string")),
            Header(name = "Set-Cookie", description = "웹 로그인 시도 쿠키", schema = Schema(type = "string")),
        ],
    )
    @SecurityRequirements
    fun startWebLogin(): ResponseEntity<Void>

    @Operation(
        summary = "웹 Apple 로그인 콜백",
        description = "Apple의 form_post를 받아 브라우저의 로그인 시도를 확인하고 결과 페이지로 이동합니다.",
        requestBody =
            RequestBody(
                required = true,
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
                        schema = Schema(implementation = AppleWebCallbackForm::class),
                    ),
                ],
            ),
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "303",
                description = "프런트엔드 결과 페이지로 이동. 성공 시 HttpOnly Refresh Token 쿠키 발급",
                headers = [
                    Header(name = "Location", description = "프런트엔드 결과 URL", schema = Schema(type = "string")),
                    Header(name = "Set-Cookie", description = "로그인 시도 만료 및 성공 시 세션 쿠키", schema = Schema(type = "string")),
                ],
            ),
            ApiResponse(responseCode = "401", description = "유효하지 않은 state 또는 콜백 입력"),
            ApiResponse(responseCode = "415", ref = CommonOpenApiResponse.UNSUPPORTED_MEDIA_TYPE),
        ],
    )
    @SecurityRequirements
    fun completeWebLogin(
        @Parameter(hidden = true) browserState: String?,
        @Parameter(hidden = true) form: AppleWebCallbackForm,
    ): ResponseEntity<Void>
}
