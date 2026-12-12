package org.com.belog.meeting.controller.swagger

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.ExampleObject
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.com.belog.global.annotation.LoginUserId
import org.com.belog.global.openapi.CommonOpenApiExample
import org.com.belog.global.openapi.CommonOpenApiResponse
import org.com.belog.global.response.CommonResponse
import org.com.belog.meeting.controller.dto.request.ConfirmMeetingDateRequest
import org.com.belog.meeting.controller.dto.request.EditDatePollCandidatesRequest
import org.com.belog.meeting.controller.dto.request.SubmitDatePollResponseRequest
import org.com.belog.meeting.controller.dto.response.MeetingDatePollResponse
import org.com.belog.meeting.controller.dto.response.MeetingDatePollResultsResponse
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestBody

@Tag(name = "Meeting Schedule", description = "만남 후보 일정 조율 및 확정 API")
interface MeetingScheduleSwagger {
    @Operation(
        summary = "후보 일정 조회",
        description = "해당 만남의 참여자가 후보 일정을 조회합니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "후보 일정 조회 성공",
                useReturnTypeSchema = true,
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        examples = [ExampleObject(value = DATE_POLL_SUCCESS_EXAMPLE)],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "400",
                description = "일정 조율 방식의 만남이 아님",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [ExampleObject(value = NOT_DATE_POLL_MEETING_EXAMPLE)],
                    ),
                ],
            ),
            ApiResponse(responseCode = "401", ref = CommonOpenApiResponse.AUTHENTICATION_REQUIRED),
            ApiResponse(
                responseCode = "403",
                description = "해당 만남의 참여자가 아님",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "만남 참여자가 아님", ref = CommonOpenApiExample.NOT_MEETING_PARTICIPANT),
                        ],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "404",
                description = "만남을 찾을 수 없음",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "만남 없음", ref = CommonOpenApiExample.MEETING_NOT_FOUND),
                        ],
                    ),
                ],
            ),
        ],
    )
    fun getDatePoll(
        @Parameter(hidden = true)
        @LoginUserId
        userId: Long,
        @Parameter(description = "만남 ID", example = "7", required = true)
        @PathVariable
        meetingId: Long,
    ): ResponseEntity<CommonResponse<MeetingDatePollResponse>>

    @Operation(
        summary = "만남 날짜 후보 수정",
        description =
            "일정 조율 중인 만남의 최초 생성자가 수정 후 전체 날짜 후보 목록을 제출합니다. " +
                "시작일과 종료일이 같은 기존 후보는 ID와 투표가 유지됩니다. " +
                "목록에서 빠진 후보는 조회와 집계에서 제외되며, 새 후보에는 기존 표가 이전되지 않습니다. " +
                "삭제된 후보만 선택한 참여자도 응답 완료 상태를 유지합니다. 수정 후 후보 ID는 후보 일정 조회 API에서 확인할 수 있습니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "날짜 후보 수정 성공",
                useReturnTypeSchema = true,
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        examples = [ExampleObject(value = DATE_POLL_CANDIDATES_UPDATED_EXAMPLE)],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "400",
                description = "잘못된 후보 개수·날짜 범위·중복·과거 날짜 또는 일정 조율 방식의 만남이 아님",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "요청값 검증 실패", ref = CommonOpenApiExample.INVALID_INPUT),
                            ExampleObject(name = "요청 본문 파싱 실패", ref = CommonOpenApiExample.INVALID_REQUEST_BODY),
                            ExampleObject(name = "일정 조율 방식이 아님", value = NOT_DATE_POLL_MEETING_EXAMPLE),
                        ],
                    ),
                ],
            ),
            ApiResponse(responseCode = "401", ref = CommonOpenApiResponse.AUTHENTICATION_REQUIRED),
            ApiResponse(
                responseCode = "403",
                description = "만남의 최초 생성자가 아님",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [ExampleObject(value = NOT_DATE_POLL_CREATOR_EXAMPLE)],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "404",
                description = "만남을 찾을 수 없음",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [ExampleObject(ref = CommonOpenApiExample.MEETING_NOT_FOUND)],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "409",
                description = "일정 조율이 종료되어 날짜 후보를 수정할 수 없음",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [ExampleObject(value = DATE_POLL_CANDIDATES_NOT_EDITABLE_EXAMPLE)],
                    ),
                ],
            ),
        ],
    )
    fun editDatePollCandidates(
        @Parameter(hidden = true)
        @LoginUserId
        userId: Long,
        @Parameter(description = "만남 ID", example = "7", required = true)
        @PathVariable
        meetingId: Long,
        @Valid
        @RequestBody
        request: EditDatePollCandidatesRequest,
    ): ResponseEntity<CommonResponse<Nothing>>

    @Operation(
        summary = "후보 일정 조율 현황 조회",
        description =
            "해당 만남의 참여자가 전체 응답 진행률과 후보 일정별 가능·불가 멤버를 조회합니다. " +
                "만남 생성자는 응답 인원과 모든 후보 일정의 가능 멤버에 포함됩니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "후보 일정 조율 현황 조회 성공",
                useReturnTypeSchema = true,
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        examples = [ExampleObject(value = DATE_POLL_RESULTS_SUCCESS_EXAMPLE)],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "400",
                description = "일정 조율 방식의 만남이 아님",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [ExampleObject(value = NOT_DATE_POLL_MEETING_EXAMPLE)],
                    ),
                ],
            ),
            ApiResponse(responseCode = "401", ref = CommonOpenApiResponse.AUTHENTICATION_REQUIRED),
            ApiResponse(
                responseCode = "403",
                description = "해당 만남의 참여자가 아님",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "만남 참여자가 아님", ref = CommonOpenApiExample.NOT_MEETING_PARTICIPANT),
                        ],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "404",
                description = "만남을 찾을 수 없음",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "만남 없음", ref = CommonOpenApiExample.MEETING_NOT_FOUND),
                        ],
                    ),
                ],
            ),
        ],
    )
    fun getDatePollResults(
        @Parameter(hidden = true)
        @LoginUserId
        userId: Long,
        @Parameter(description = "만남 ID", example = "7", required = true)
        @PathVariable
        meetingId: Long,
    ): ResponseEntity<CommonResponse<MeetingDatePollResultsResponse>>

    @Operation(
        summary = "내 가능한 후보 일정 응답",
        description =
            "만남 생성자를 제외한 참여자가 참석 가능한 후보 일정을 한 번만 제출합니다. " +
                "빈 배열은 모든 후보 일정에 참석할 수 없다는 응답이며, 제출 후에는 변경할 수 없습니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "후보 일정 응답 성공",
                useReturnTypeSchema = true,
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        examples = [ExampleObject(value = DATE_POLL_RESPONSE_SUBMITTED_EXAMPLE)],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "400",
                description = "요청값 검증 실패 또는 유효하지 않은 후보 일정",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "요청값 검증 실패", ref = CommonOpenApiExample.INVALID_INPUT),
                            ExampleObject(name = "중복 후보 일정", value = DUPLICATE_AVAILABLE_DATE_EXAMPLE),
                            ExampleObject(name = "다른 만남의 후보 일정", value = INVALID_AVAILABLE_DATE_EXAMPLE),
                            ExampleObject(name = "일정 조율 방식이 아님", value = NOT_DATE_POLL_MEETING_EXAMPLE),
                        ],
                    ),
                ],
            ),
            ApiResponse(responseCode = "401", ref = CommonOpenApiResponse.AUTHENTICATION_REQUIRED),
            ApiResponse(
                responseCode = "403",
                description = "참여자가 아니거나 만남 생성자임",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "참여자가 아님", ref = CommonOpenApiExample.NOT_MEETING_PARTICIPANT),
                            ExampleObject(name = "생성자 응답", value = CREATOR_CANNOT_RESPOND_EXAMPLE),
                        ],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "404",
                description = "만남을 찾을 수 없음",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "만남 없음", ref = CommonOpenApiExample.MEETING_NOT_FOUND),
                        ],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "409",
                description = "일정 조율 중이 아니거나 이미 응답함",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "일정 조율 종료", value = DATE_POLL_NOT_SCHEDULING_EXAMPLE),
                            ExampleObject(name = "응답 완료", value = DATE_POLL_ALREADY_RESPONDED_EXAMPLE),
                        ],
                    ),
                ],
            ),
        ],
    )
    fun submitMyDatePollResponse(
        @Parameter(hidden = true)
        @LoginUserId
        userId: Long,
        @Parameter(description = "만남 ID", example = "7", required = true)
        @PathVariable
        meetingId: Long,
        @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = true,
            content = [
                Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = Schema(implementation = SubmitDatePollResponseRequest::class),
                    examples = [
                        ExampleObject(name = "가능한 일정 선택", value = DATE_POLL_RESPONSE_REQUEST_EXAMPLE),
                        ExampleObject(name = "모든 일정 불가", value = NO_AVAILABLE_DATE_REQUEST_EXAMPLE),
                    ],
                ),
            ],
        )
        @Valid
        @RequestBody
        request: SubmitDatePollResponseRequest,
    ): ResponseEntity<CommonResponse<Nothing>>

    @Operation(
        summary = "미응답자 리마인드",
        description =
            "만남 방장이 후보 일정에 아직 응답하지 않은 참여자에게 리마인드 알림을 전송합니다. " +
                "응답 성공은 푸시 전달 완료가 아니라 알림 저장 완료를 의미하며, " +
                "같은 만남에는 마지막 전송 후 1분이 지나야 다시 전송할 수 있습니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "204",
                description = "미응답자 리마인드 전송 성공",
            ),
            ApiResponse(
                responseCode = "400",
                description = "일정 조율 방식의 만남이 아님",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [ExampleObject(value = NOT_DATE_POLL_MEETING_EXAMPLE)],
                    ),
                ],
            ),
            ApiResponse(responseCode = "401", ref = CommonOpenApiResponse.AUTHENTICATION_REQUIRED),
            ApiResponse(
                responseCode = "403",
                description = "만남 방장이 아님",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "만남 방장이 아님", ref = CommonOpenApiExample.NOT_MEETING_OWNER),
                        ],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "404",
                description = "만남을 찾을 수 없음",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "만남 없음", ref = CommonOpenApiExample.MEETING_NOT_FOUND),
                        ],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "409",
                description = "일정 조율 중이 아니거나 미응답자가 없음",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "일정 조율 종료", value = MEETING_DATE_NOT_SCHEDULING_EXAMPLE),
                            ExampleObject(name = "미응답자 없음", value = DATE_POLL_REMINDER_TARGET_NOT_FOUND_EXAMPLE),
                        ],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "429",
                description = "마지막 리마인드 후 1분이 지나지 않음",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [ExampleObject(value = DATE_POLL_REMINDER_TOO_FREQUENT_EXAMPLE)],
                    ),
                ],
            ),
        ],
    )
    fun remindUnrespondedParticipants(
        @Parameter(hidden = true)
        @LoginUserId
        userId: Long,
        @Parameter(description = "만남 ID", example = "7", required = true)
        @PathVariable
        meetingId: Long,
    ): ResponseEntity<Void>

    @Operation(
        summary = "후보 일정 확정",
        description =
            "만남 생성자가 조율 중인 만남에 등록된 후보 일정 하나를 최종 일정으로 확정합니다. " +
                "동일한 후보 일정으로 재요청하면 멱등하게 성공합니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "만남 일정 확정 성공",
                useReturnTypeSchema = true,
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        examples = [ExampleObject(value = MEETING_DATE_CONFIRMED_EXAMPLE)],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "400",
                description = "요청값, 일정 방식 또는 후보 일정 검증 실패",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "요청값 검증 실패", ref = CommonOpenApiExample.INVALID_INPUT),
                            ExampleObject(name = "일정 조율 방식이 아님", value = NOT_DATE_POLL_MEETING_EXAMPLE),
                            ExampleObject(name = "유효하지 않은 후보 일정", value = INVALID_AVAILABLE_DATE_EXAMPLE),
                            ExampleObject(name = "과거 후보 일정", ref = CommonOpenApiExample.PAST_MEETING_DATE_SELECTION),
                        ],
                    ),
                ],
            ),
            ApiResponse(responseCode = "401", ref = CommonOpenApiResponse.AUTHENTICATION_REQUIRED),
            ApiResponse(
                responseCode = "403",
                description = "만남 생성자가 아님",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "만남 방장이 아님", ref = CommonOpenApiExample.NOT_MEETING_OWNER),
                        ],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "404",
                description = "만남을 찾을 수 없음",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "만남 없음", ref = CommonOpenApiExample.MEETING_NOT_FOUND),
                        ],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "409",
                description = "일정 조율 중인 만남이 아님",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [ExampleObject(value = MEETING_DATE_NOT_SCHEDULING_EXAMPLE)],
                    ),
                ],
            ),
        ],
    )
    fun confirmMeetingDate(
        @Parameter(hidden = true)
        @LoginUserId
        userId: Long,
        @Parameter(description = "만남 ID", example = "7", required = true)
        @PathVariable
        meetingId: Long,
        @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = true,
            content = [
                Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = Schema(implementation = ConfirmMeetingDateRequest::class),
                    examples = [ExampleObject(value = CONFIRM_MEETING_DATE_REQUEST_EXAMPLE)],
                ),
            ],
        )
        @Valid
        @RequestBody
        request: ConfirmMeetingDateRequest,
    ): ResponseEntity<CommonResponse<Nothing>>
}

private const val CONFIRM_MEETING_DATE_REQUEST_EXAMPLE =
    """{"candidateDateRangeId":101}"""

private const val MEETING_DATE_CONFIRMED_EXAMPLE =
    """{"code":"MEETING-S005","message":"만남 일정을 확정했습니다.","data":null}"""

private const val MEETING_DATE_NOT_SCHEDULING_EXAMPLE =
    """{"code":"MEETING-E020","message":"일정 조율 중인 만남만 확정할 수 있습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-22T00:00:00Z"}}"""

private const val NOT_DATE_POLL_MEETING_EXAMPLE =
    """{"code":"MEETING-E012","message":"일정 조율 방식의 만남이 아닙니다.","data":{"fieldErrors":[],"timestamp":"2026-09-22T00:00:00Z"}}"""

private const val INVALID_AVAILABLE_DATE_EXAMPLE =
    """{"code":"MEETING-E017","message":"해당 만남의 후보 일정이 아닙니다.","data":{"fieldErrors":[],"timestamp":"2026-09-22T00:00:00Z"}}"""

private const val DATE_POLL_RESPONSE_REQUEST_EXAMPLE =
    """{"candidateDateRangeIds":[101,103]}"""

private const val NO_AVAILABLE_DATE_REQUEST_EXAMPLE =
    """{"candidateDateRangeIds":[]}"""

private const val DATE_POLL_SUCCESS_EXAMPLE =
    """{"code":"MEETING-S002","message":"후보 일정을 조회했습니다.","data":{"meetingId":7,"status":"SCHEDULING","candidateDateRanges":[{"id":101,"startDate":"2026-10-03","endDate":"2026-10-04"},{"id":103,"startDate":"2026-10-10","endDate":"2026-10-11"}]}}"""

private const val DATE_POLL_RESULTS_SUCCESS_EXAMPLE =
    """{"code":"MEETING-S004","message":"후보 일정 조율 현황을 조회했습니다.","data":{"meetingId":7,"totalParticipantCount":5,"respondedParticipantCount":4,"candidateDateResults":[{"candidateDateRangeId":101,"startDate":"2026-10-03","endDate":"2026-10-04","rank":1,"availableCount":3,"availableMembers":[{"groupMemberId":21,"nickname":"생성자"},{"groupMemberId":22,"nickname":"참여자1"},{"groupMemberId":23,"nickname":"참여자2"}],"unavailableMembers":[{"groupMemberId":24,"nickname":"모두불가"}]}]}}"""

private const val DATE_POLL_RESPONSE_SUBMITTED_EXAMPLE =
    """{"code":"MEETING-S003","message":"가능한 후보 일정 응답을 완료했습니다.","data":null}"""

private const val DATE_POLL_CANDIDATES_UPDATED_EXAMPLE =
    """{"code":"MEETING-S015","message":"만남 날짜 후보를 수정했습니다.","data":null}"""

private const val NOT_DATE_POLL_CREATOR_EXAMPLE =
    """{"code":"MEETING-E033","message":"날짜 후보를 등록한 만남 생성자만 후보를 수정할 수 있습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-22T00:00:00Z"}}"""

private const val DATE_POLL_CANDIDATES_NOT_EDITABLE_EXAMPLE =
    """{"code":"MEETING-E034","message":"일정 조율 중인 만남의 날짜 후보만 수정할 수 있습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-22T00:00:00Z"}}"""

private const val CREATOR_CANNOT_RESPOND_EXAMPLE =
    """{"code":"MEETING-E013","message":"만남 생성자는 후보 일정에 응답할 수 없습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-22T00:00:00Z"}}"""

private const val DATE_POLL_NOT_SCHEDULING_EXAMPLE =
    """{"code":"MEETING-E014","message":"일정 조율 중인 만남에만 응답할 수 있습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-22T00:00:00Z"}}"""

private const val DATE_POLL_ALREADY_RESPONDED_EXAMPLE =
    """{"code":"MEETING-E015","message":"후보 일정 응답을 이미 완료했습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-22T00:00:00Z"}}"""

private const val DUPLICATE_AVAILABLE_DATE_EXAMPLE =
    """{"code":"MEETING-E016","message":"중복된 후보 일정이 선택되었습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-22T00:00:00Z"}}"""

private const val DATE_POLL_REMINDER_TARGET_NOT_FOUND_EXAMPLE =
    """{"code":"MEETING-E024","message":"리마인드를 전송할 미응답자가 없습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-22T00:00:00Z"}}"""

private const val DATE_POLL_REMINDER_TOO_FREQUENT_EXAMPLE =
    """{"code":"MEETING-E025","message":"일정 조율 리마인드는 1분 후에 다시 보낼 수 있습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-22T00:00:00Z"}}"""
