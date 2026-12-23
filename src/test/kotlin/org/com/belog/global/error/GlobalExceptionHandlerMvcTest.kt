package org.com.belog.global.error

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import jakarta.validation.Valid
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import org.assertj.core.api.Assertions.assertThat
import org.com.belog.auth.code.AuthErrorCode
import org.com.belog.global.response.code.CommonErrorCode
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.validation.BindException
import org.springframework.validation.MapBindingResult
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.client.RestClientResponseException

@WebMvcTest(controllers = [GlobalExceptionHandlerMvcTest.TestController::class])
@Import(GlobalExceptionHandler::class, GlobalExceptionHandlerMvcTest.TestController::class)
@DisplayName("전역 예외 처리 테스트")
class GlobalExceptionHandlerMvcTest {
    @Autowired
    private lateinit var mockMvc: MockMvc

    @Test
    @DisplayName("4xx 비즈니스 예외는 요청 값 없이 라우트와 오류 코드만 WARN 로그로 남긴다")
    fun businessErrorLogsOnlyRequestMetadata() {
        val events =
            captureHandlerLogs {
                mockMvc
                    .perform(get("/test/denied/private-path?query=private-query").header("Authorization", "Bearer private-token"))
                    .andExpect(status().isForbidden)
                    .andExpect(jsonPath("$.code").value("CMN-E006"))
            }

        val event = events.single()
        assertThat(event.level).isEqualTo(Level.WARN)
        assertThat(event.formattedMessage).isEqualTo("Client request failed")
        assertThat(event.throwableProxy).isNull()
        assertThat(event.fields()).isEqualTo(
            mapOf(
                "http_method" to "GET",
                "http_path" to "/test/denied/{id}",
                "http_status" to 403,
                "error_code" to "CMN-E006",
            ),
        )
    }

    @Test
    @DisplayName("5xx 비즈니스 예외는 원인 메시지 없이 예외 종류와 상태를 ERROR 로그로 남긴다")
    fun serverBusinessErrorLogsCauseWithoutMessage() {
        val events =
            captureHandlerLogs {
                mockMvc
                    .perform(get("/test/unavailable"))
                    .andExpect(status().isBadGateway)
                    .andExpect(jsonPath("$.code").value("AUTH-E003"))
            }

        val event = events.single()
        assertThat(event.level).isEqualTo(Level.ERROR)
        assertThat(event.throwableProxy).isNull()
        assertThat(event.fields()).isEqualTo(
            mapOf(
                "http_method" to "GET",
                "http_path" to "/test/unavailable",
                "http_status" to 502,
                "error_code" to "AUTH-E003",
                "cause_types" to "RestClientResponseException",
                "cause_http_status" to 503,
            ),
        )
    }

    @Test
    @DisplayName("경로 변수의 타입이 올바르지 않으면 400 응답을 반환한다")
    fun invalidPathVariableTypeReturnsBadRequest() {
        mockMvc
            .perform(get("/test/numbers/not-a-number"))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("CMN-E001"))
            .andExpect(jsonPath("$.data.fieldErrors[0].field").value("id"))
    }

    @Test
    @DisplayName("필수 요청 파라미터가 누락되면 400 응답을 반환한다")
    fun missingRequestParameterReturnsBadRequest() {
        val events =
            captureHandlerLogs {
                mockMvc
                    .perform(get("/test/required"))
                    .andExpect(status().isBadRequest)
                    .andExpect(jsonPath("$.code").value("CMN-E001"))
            }

        assertThat(events.single().fields()).containsEntry("field_names", "query")
    }

    @Test
    @DisplayName("메서드 파라미터 검증에 실패하면 400 응답을 반환한다")
    fun methodValidationFailureReturnsBadRequest() {
        mockMvc
            .perform(get("/test/validated").param("page", "0"))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("CMN-E001"))
            .andExpect(jsonPath("$.data.fieldErrors").isArray)
    }

    @Test
    @DisplayName("잘못된 인자로 도메인 검증에 실패하면 400 응답을 반환한다")
    fun illegalArgumentReturnsBadRequest() {
        mockMvc
            .perform(get("/test/illegal-argument"))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("CMN-E001"))
    }

    @Test
    @DisplayName("중첩된 요청 필드 검증에 실패하면 전체 필드 경로를 반환한다")
    fun nestedRequestValidationFailureReturnsFullFieldPath() {
        val events =
            captureHandlerLogs {
                mockMvc
                    .perform(
                        post("/test/nested")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""{"profile":{"nickname":"","note":"private-body"}}"""),
                    ).andExpect(status().isBadRequest)
                    .andExpect(jsonPath("$.data.fieldErrors[0].field").value("profile.nickname"))
            }

        val event = events.single()
        assertThat(event.fields()).isEqualTo(
            mapOf(
                "http_method" to "POST",
                "http_path" to "/test/nested",
                "http_status" to 400,
                "error_code" to "CMN-E001",
                "field_names" to "profile.nickname",
            ),
        )
        assertThat(event.formattedMessage).isEqualTo("Client request failed")
        assertThat(event.throwableProxy).isNull()
    }

    @Test
    @DisplayName("지원하지 않는 Content-Type이면 415 응답을 반환한다")
    fun unsupportedContentTypeReturnsUnsupportedMediaType() {
        val events =
            captureHandlerLogs {
                mockMvc
                    .perform(post("/test/json").contentType(MediaType.TEXT_PLAIN))
                    .andExpect(status().isUnsupportedMediaType)
                    .andExpect(jsonPath("$.code").value("CMN-E007"))
            }

        assertThat(events.single().fields()).containsEntry("http_path", "unresolved")
    }

    @Test
    @DisplayName("지원하지 않는 응답 형식을 요청하면 406 응답을 반환한다")
    fun unacceptableResponseTypeReturnsNotAcceptable() {
        mockMvc
            .perform(get("/test/json").accept(MediaType.APPLICATION_XML))
            .andExpect(status().isNotAcceptable)
    }

    @Test
    @DisplayName("바인딩에 실패하면 필드 오류와 함께 400 응답을 반환한다")
    fun bindExceptionReturnsBadRequestWithFieldErrors() {
        val bindingResult = MapBindingResult(hashMapOf<String, Any>(), "request")
        bindingResult.rejectValue("name", "required", "이름은 필수입니다.")

        val response = GlobalExceptionHandler().handleBindException(BindException(bindingResult), MockHttpServletRequest())
        val body = requireNotNull(response.body)

        assertThat(response.statusCode.value()).isEqualTo(400)
        assertThat(body.code).isEqualTo("CMN-E001")
        assertThat(
            body.data
                ?.fieldErrors
                ?.first()
                ?.field,
        ).isEqualTo("name")
    }

    @Test
    @DisplayName("매핑되지 않은 경로를 요청하면 404 응답을 반환한다")
    fun unmappedRequestReturnsNotFound() {
        val events =
            captureHandlerLogs {
                mockMvc
                    .perform(get("/not-found"))
                    .andExpect(status().isNotFound)
                    .andExpect(jsonPath("$.code").value("CMN-E003"))
            }

        assertThat(events).isEmpty()
    }

    @Test
    @DisplayName("처리되지 않은 5xx 예외는 기존 ERROR 로그를 유지한다")
    fun unexpectedErrorKeepsExistingErrorLog() {
        val events =
            captureHandlerLogs {
                mockMvc
                    .perform(get("/test/unexpected"))
                    .andExpect(status().isInternalServerError)
                    .andExpect(jsonPath("$.code").value("CMN-E999"))
            }

        val event = events.single()
        assertThat(event.level).isEqualTo(Level.ERROR)
        assertThat(event.formattedMessage).isEqualTo("Unexpected server error")
        assertThat(event.throwableProxy).isNotNull()
    }

    private fun captureHandlerLogs(action: () -> Unit): List<ILoggingEvent> {
        val logger = LoggerFactory.getLogger(GlobalExceptionHandler::class.java) as Logger
        val appender = ListAppender<ILoggingEvent>()
        appender.start()
        logger.addAppender(appender)
        try {
            action()
            return appender.list.toList()
        } finally {
            logger.detachAppender(appender)
            appender.stop()
        }
    }

    private fun ILoggingEvent.fields(): Map<String, Any?> = keyValuePairs.orEmpty().associate { it.key to it.value }

    @RestController
    @RequestMapping("/test")
    class TestController {
        @GetMapping("/denied/{id}")
        fun denied(): Nothing = throw BusinessException(CommonErrorCode.ACCESS_DENIED)

        @GetMapping("/unavailable")
        fun unavailable(): Nothing =
            throw BusinessException(
                AuthErrorCode.GOOGLE_AUTH_SERVER_ERROR,
                RestClientResponseException("private-response", 503, "Service Unavailable", null, null, null),
            )

        @GetMapping("/unexpected")
        fun unexpected(): Nothing = error("unexpected")

        @GetMapping("/numbers/{id}")
        fun number(
            @PathVariable(name = "id") id: Long,
        ) = Unit

        @GetMapping("/required")
        fun required(
            @RequestParam(name = "query") query: String,
        ) = Unit

        @GetMapping("/validated")
        fun validated(
            @RequestParam(name = "page") @Min(1) page: Int,
        ) = Unit

        @GetMapping("/illegal-argument")
        fun illegalArgument(): Nothing = throw IllegalArgumentException("잘못된 인자")

        @PostMapping(value = ["/json"], consumes = [MediaType.APPLICATION_JSON_VALUE])
        fun consumeJson() = Unit

        @PostMapping("/nested")
        fun nested(
            @Valid @RequestBody request: NestedRequest,
        ) = Unit

        @GetMapping(value = ["/json"], produces = [MediaType.APPLICATION_JSON_VALUE])
        fun produceJson() = Unit
    }

    data class NestedRequest(
        @field:Valid
        val profile: ProfileRequest,
    )

    data class ProfileRequest(
        @field:NotBlank
        val nickname: String,
        val note: String? = null,
    )
}
