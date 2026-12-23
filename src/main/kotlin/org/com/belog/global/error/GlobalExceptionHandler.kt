package org.com.belog.global.error

import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.ConstraintViolationException
import org.com.belog.global.response.CommonResponse
import org.com.belog.global.response.code.CommonErrorCode
import org.com.belog.global.response.code.ErrorCode
import org.slf4j.LoggerFactory
import org.slf4j.spi.LoggingEventBuilder
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.validation.BindException
import org.springframework.validation.BindingResult
import org.springframework.validation.method.ParameterErrors
import org.springframework.validation.method.ParameterValidationResult
import org.springframework.web.HttpMediaTypeNotAcceptableException
import org.springframework.web.HttpMediaTypeNotSupportedException
import org.springframework.web.HttpRequestMethodNotSupportedException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.MissingRequestCookieException
import org.springframework.web.bind.MissingRequestHeaderException
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.bind.ServletRequestBindingException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.client.RestClientResponseException
import org.springframework.web.method.annotation.HandlerMethodValidationException
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.multipart.support.MissingServletRequestPartException
import org.springframework.web.servlet.HandlerMapping
import org.springframework.web.servlet.NoHandlerFoundException
import org.springframework.web.servlet.resource.NoResourceFoundException

@RestControllerAdvice
class GlobalExceptionHandler {
    @ExceptionHandler(BusinessException::class)
    fun handleBusinessException(
        exception: BusinessException,
        request: HttpServletRequest,
    ): ResponseEntity<CommonResponse<ErrorMetadata>> =
        if (exception.errorCode.status.is5xxServerError) {
            logServerError(request, exception)
            createResponse(exception.errorCode)
        } else {
            createLoggedResponse(request, exception.errorCode)
        }

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun handleMethodArgumentNotValid(
        exception: MethodArgumentNotValidException,
        request: HttpServletRequest,
    ): ResponseEntity<CommonResponse<ErrorMetadata>> =
        createLoggedResponse(request, CommonErrorCode.INVALID_INPUT, toFieldErrors(exception.bindingResult))

    @ExceptionHandler(BindException::class)
    fun handleBindException(
        exception: BindException,
        request: HttpServletRequest,
    ): ResponseEntity<CommonResponse<ErrorMetadata>> =
        createLoggedResponse(request, CommonErrorCode.INVALID_INPUT, toFieldErrors(exception.bindingResult))

    @ExceptionHandler(ConstraintViolationException::class)
    fun handleConstraintViolation(
        exception: ConstraintViolationException,
        request: HttpServletRequest,
    ): ResponseEntity<CommonResponse<ErrorMetadata>> {
        val fieldErrors =
            exception.constraintViolations.map { violation ->
                FieldErrorDetail(violation.propertyPath.toString(), violation.message)
            }

        return createLoggedResponse(request, CommonErrorCode.INVALID_INPUT, fieldErrors)
    }

    @ExceptionHandler(HandlerMethodValidationException::class)
    fun handleHandlerMethodValidation(
        exception: HandlerMethodValidationException,
        request: HttpServletRequest,
    ): ResponseEntity<CommonResponse<ErrorMetadata>> {
        val fieldErrors =
            exception.parameterValidationResults.flatMap(::toFieldErrors) +
                exception.crossParameterValidationResults.map { error ->
                    FieldErrorDetail("request", error.defaultMessage)
                }

        return createLoggedResponse(request, CommonErrorCode.INVALID_INPUT, fieldErrors)
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException::class)
    fun handleMethodArgumentTypeMismatch(
        exception: MethodArgumentTypeMismatchException,
        request: HttpServletRequest,
    ): ResponseEntity<CommonResponse<ErrorMetadata>> {
        val fieldError = FieldErrorDetail(exception.name, "올바른 형식의 값을 입력해 주세요.")
        return createLoggedResponse(request, CommonErrorCode.INVALID_INPUT, listOf(fieldError))
    }

    @ExceptionHandler(IllegalArgumentException::class)
    fun handleIllegalArgument(request: HttpServletRequest): ResponseEntity<CommonResponse<ErrorMetadata>> =
        createLoggedResponse(request, CommonErrorCode.INVALID_INPUT)

    @ExceptionHandler(
        MissingServletRequestParameterException::class,
        MissingRequestHeaderException::class,
        MissingRequestCookieException::class,
    )
    fun handleMissingRequestValue(
        exception: ServletRequestBindingException,
        request: HttpServletRequest,
    ): ResponseEntity<CommonResponse<ErrorMetadata>> {
        val field =
            when (exception) {
                is MissingServletRequestParameterException -> exception.parameterName
                is MissingRequestHeaderException -> exception.headerName
                is MissingRequestCookieException -> exception.cookieName
                else -> null
            }
        logClientError(request, CommonErrorCode.INVALID_INPUT, listOfNotNull(field))
        return createResponse(CommonErrorCode.INVALID_INPUT)
    }

    @ExceptionHandler(MissingServletRequestPartException::class)
    fun handleMissingServletRequestPart(
        exception: MissingServletRequestPartException,
        request: HttpServletRequest,
    ): ResponseEntity<CommonResponse<ErrorMetadata>> {
        val fieldError = FieldErrorDetail(exception.requestPartName, "필수 요청 파트입니다.")
        return createLoggedResponse(request, CommonErrorCode.INVALID_INPUT, listOf(fieldError))
    }

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun handleHttpMessageNotReadable(request: HttpServletRequest): ResponseEntity<CommonResponse<ErrorMetadata>> =
        createLoggedResponse(request, CommonErrorCode.INVALID_REQUEST_BODY)

    @ExceptionHandler(NoHandlerFoundException::class, NoResourceFoundException::class)
    fun handleNoResourceFound(): ResponseEntity<CommonResponse<ErrorMetadata>> = createResponse(CommonErrorCode.RESOURCE_NOT_FOUND)

    @ExceptionHandler(HttpRequestMethodNotSupportedException::class)
    fun handleMethodNotSupported(request: HttpServletRequest): ResponseEntity<CommonResponse<ErrorMetadata>> =
        createLoggedResponse(request, CommonErrorCode.METHOD_NOT_ALLOWED)

    @ExceptionHandler(HttpMediaTypeNotSupportedException::class)
    fun handleMediaTypeNotSupported(request: HttpServletRequest): ResponseEntity<CommonResponse<ErrorMetadata>> =
        createLoggedResponse(request, CommonErrorCode.UNSUPPORTED_MEDIA_TYPE)

    @ExceptionHandler(HttpMediaTypeNotAcceptableException::class)
    fun handleMediaTypeNotAcceptable(request: HttpServletRequest): ResponseEntity<Void> {
        logClientError(request, CommonErrorCode.NOT_ACCEPTABLE)
        return ResponseEntity.status(CommonErrorCode.NOT_ACCEPTABLE.status).build()
    }

    @ExceptionHandler(Exception::class)
    fun handleUnexpectedException(exception: Exception): ResponseEntity<CommonResponse<ErrorMetadata>> {
        log.error("Unexpected server error", exception)
        return createResponse(CommonErrorCode.INTERNAL_SERVER_ERROR)
    }

    private fun createLoggedResponse(
        request: HttpServletRequest,
        errorCode: ErrorCode,
        fieldErrors: List<FieldErrorDetail> = emptyList(),
    ): ResponseEntity<CommonResponse<ErrorMetadata>> {
        if (errorCode.status.is4xxClientError) {
            logClientError(request, errorCode, fieldErrors.map { it.field })
        }
        return createResponse(errorCode, fieldErrors)
    }

    private fun logServerError(
        request: HttpServletRequest,
        exception: BusinessException,
    ) {
        val event = log.atError().addRequestFields(request, exception.errorCode)
        exception.cause?.let { cause ->
            event.addKeyValue("cause_types", cause.typeChain())
            cause.causeChain().filterIsInstance<RestClientResponseException>().firstOrNull()?.let { response ->
                event.addKeyValue("cause_http_status", response.statusCode.value())
            }
        }
        event.log("Server error response")
    }

    private fun logClientError(
        request: HttpServletRequest,
        errorCode: ErrorCode,
        fieldNames: List<String> = emptyList(),
    ) {
        val event = log.atWarn().addRequestFields(request, errorCode)
        if (fieldNames.isNotEmpty()) {
            event.addKeyValue("field_names", fieldNames.distinct().sorted().joinToString(","))
        }
        event.log("Client request failed")
    }

    private fun LoggingEventBuilder.addRequestFields(
        request: HttpServletRequest,
        errorCode: ErrorCode,
    ): LoggingEventBuilder {
        val path = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE)?.toString() ?: UNRESOLVED_PATH
        return addKeyValue("http_method", request.method)
            .addKeyValue("http_path", path)
            .addKeyValue("http_status", errorCode.status.value())
            .addKeyValue("error_code", errorCode.code)
    }

    private fun createResponse(
        errorCode: ErrorCode,
        fieldErrors: List<FieldErrorDetail> = emptyList(),
    ): ResponseEntity<CommonResponse<ErrorMetadata>> =
        ResponseEntity
            .status(errorCode.status)
            .body(CommonResponse.error(errorCode, ErrorMetadata.of(fieldErrors)))

    private fun toFieldErrors(bindingResult: BindingResult): List<FieldErrorDetail> =
        bindingResult.fieldErrors.map { error -> FieldErrorDetail(error.field, error.defaultMessage) }

    private fun toFieldErrors(result: ParameterValidationResult): List<FieldErrorDetail> {
        if (result is ParameterErrors) {
            return result.fieldErrors.map { error -> FieldErrorDetail(error.field, error.defaultMessage) }
        }

        val field = result.methodParameter.parameterName ?: "argument"
        return result.resolvableErrors.map { error -> FieldErrorDetail(field, error.defaultMessage) }
    }

    companion object {
        private const val UNRESOLVED_PATH = "unresolved"
        private val log = LoggerFactory.getLogger(GlobalExceptionHandler::class.java)
    }
}
