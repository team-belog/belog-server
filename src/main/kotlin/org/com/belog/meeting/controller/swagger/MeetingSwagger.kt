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
import org.com.belog.meeting.controller.dto.request.CreateMeetingRequest
import org.com.belog.meeting.controller.dto.request.UpdateMeetingMembersRequest
import org.com.belog.meeting.controller.dto.request.UpdateMeetingRequest
import org.com.belog.meeting.controller.dto.response.CreateMeetingResponse
import org.com.belog.meeting.controller.dto.response.MeetingDetailResponse
import org.com.belog.meeting.controller.dto.response.MeetingMemberOptionsResponse
import org.com.belog.meeting.controller.dto.response.MeetingMembersResponse
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestBody

@Tag(name = "Meeting", description = "만남 관련 API")
interface MeetingSwagger {
    @Operation(
        summary = "만남 생성",
        description =
            "그룹 멤버가 만남을 생성합니다. schedule.type에 따라 날짜를 바로 확정하거나 후보 날짜 조율을 시작합니다.\n\n" +
                "- FIXED: 날짜를 바로 확정하는 방식\n" +
                "- POLL: 후보 날짜를 등록해 조율하는 방식\n\n" +
                "생성자는 참여자에 자동으로 포함되며, participantMemberIds에는 같은 그룹의 다른 멤버 ID만 전달할 수 있습니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "201",
                description = "만남 생성 성공",
                useReturnTypeSchema = true,
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        examples = [
                            ExampleObject(
                                name = "확정 일정 만남 생성",
                                value = CREATE_FIXED_MEETING_SUCCESS_EXAMPLE,
                            ),
                            ExampleObject(
                                name = "일정 조율 만남 생성",
                                value = CREATE_POLL_MEETING_SUCCESS_EXAMPLE,
                            ),
                        ],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "400",
                description = "요청값, 참여자 또는 일정 범위 검증 실패",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "요청값 검증 실패", ref = CommonOpenApiExample.INVALID_INPUT),
                            ExampleObject(name = "다른 그룹의 참여자", value = INVALID_PARTICIPANT_EXAMPLE),
                            ExampleObject(name = "중복 참여자", value = DUPLICATE_PARTICIPANT_EXAMPLE),
                            ExampleObject(name = "생성자를 참여자로 지정", value = CREATOR_INCLUDED_EXAMPLE),
                            ExampleObject(name = "과거 날짜", value = PAST_MEETING_DATE_EXAMPLE),
                            ExampleObject(name = "잘못된 일정 범위", value = INVALID_MEETING_DATE_RANGE_EXAMPLE),
                            ExampleObject(name = "중복 후보 일정", value = DUPLICATE_CANDIDATE_DATE_RANGE_EXAMPLE),
                        ],
                    ),
                ],
            ),
            ApiResponse(responseCode = "401", ref = CommonOpenApiResponse.AUTHENTICATION_REQUIRED),
            ApiResponse(
                responseCode = "403",
                description = "그룹 멤버가 아님",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "그룹 멤버가 아님", ref = CommonOpenApiExample.NOT_GROUP_MEMBER),
                        ],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "404",
                description = "그룹을 찾을 수 없음",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "그룹 없음", ref = CommonOpenApiExample.GROUP_NOT_FOUND),
                        ],
                    ),
                ],
            ),
        ],
    )
    fun createMeeting(
        @Parameter(hidden = true)
        @LoginUserId
        userId: Long,
        @Parameter(description = "그룹 ID", example = "1", required = true)
        @PathVariable
        groupId: Long,
        @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = true,
            content = [
                Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = Schema(implementation = CreateMeetingRequest::class),
                    examples = [
                        ExampleObject(
                            name = "확정 일정 만남",
                            value = CREATE_FIXED_MEETING_REQUEST_EXAMPLE,
                        ),
                        ExampleObject(
                            name = "일정 조율 만남",
                            value = CREATE_POLL_MEETING_REQUEST_EXAMPLE,
                        ),
                    ],
                ),
            ],
        )
        @Valid
        @RequestBody
        request: CreateMeetingRequest,
    ): ResponseEntity<CommonResponse<CreateMeetingResponse>>

    @Operation(
        summary = "만남 수정",
        description =
            "만남 생성자가 만남명, 장소와 확정된 일정을 수정합니다. " +
                "일정 조율 중인 만남은 startDate와 endDate에 null을 전달해야 하며, " +
                "종료된 만남은 일정은 유지한 채 만남명과 장소만 수정할 수 있습니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "만남 수정 성공",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [ExampleObject(value = UPDATE_MEETING_SUCCESS_EXAMPLE)],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "400",
                description = "요청값 또는 일정 범위 검증 실패",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "요청값 검증 실패", ref = CommonOpenApiExample.INVALID_INPUT),
                            ExampleObject(name = "잘못된 일정 범위", value = INVALID_MEETING_DATE_RANGE_EXAMPLE),
                            ExampleObject(name = "확정 일정 누락", value = MEETING_DATE_REQUIRED_EXAMPLE),
                            ExampleObject(name = "과거 일정", value = PAST_MEETING_DATE_SELECTION_EXAMPLE),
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
                description = "만남 상태상 일정 변경 불가",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "종료된 만남", value = MEETING_ALREADY_ENDED_EXAMPLE),
                            ExampleObject(name = "일정 조율 중인 만남", value = MEETING_DATE_NOT_CONFIRMED_EXAMPLE),
                        ],
                    ),
                ],
            ),
            ApiResponse(responseCode = "500", ref = CommonOpenApiResponse.INTERNAL_SERVER_ERROR),
        ],
    )
    fun updateMeeting(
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
                    schema = Schema(implementation = UpdateMeetingRequest::class),
                    examples = [ExampleObject(value = UPDATE_MEETING_REQUEST_EXAMPLE)],
                ),
            ],
        )
        @Valid
        @RequestBody
        request: UpdateMeetingRequest,
    ): ResponseEntity<CommonResponse<Nothing>>

    @Operation(
        summary = "만남 삭제",
        description =
            "만남 생성자가 만남을 삭제합니다. 삭제 시각을 기록하는 soft delete 방식이며, " +
                "연관 데이터와 S3 객체는 보존됩니다. 이미 삭제된 만남은 찾을 수 없는 만남으로 처리합니다. " +
                "완료되지 않은 정산 요청이 있으면 삭제할 수 없으며, 이미 생성된 Post-log 티켓은 삭제 후에도 조회할 수 있습니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "204",
                description = "만남 삭제 성공",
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
                description = "만남을 찾을 수 없거나 이미 삭제됨",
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
                description = "완료되지 않은 정산 요청이 있음",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [ExampleObject(value = UNSETTLED_SETTLEMENT_REQUEST_EXISTS_EXAMPLE)],
                    ),
                ],
            ),
            ApiResponse(responseCode = "500", ref = CommonOpenApiResponse.INTERNAL_SERVER_ERROR),
        ],
    )
    fun deleteMeeting(
        @Parameter(hidden = true)
        @LoginUserId
        userId: Long,
        @Parameter(description = "만남 ID", example = "7", required = true)
        @PathVariable
        meetingId: Long,
    ): ResponseEntity<Void>

    @Operation(
        summary = "만남 종료",
        description =
            "만남 방장이 만남을 종료합니다. 일정이 확정된 만남은 시작일부터 종료할 수 있으며, " +
                "Pre-log 계획, Bill-log 지출, Post-log 사진이 각각 1개 이상 등록되어 있어야 합니다. " +
                "종료한 만남은 되돌릴 수 없습니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "만남 종료 성공",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [ExampleObject(value = END_MEETING_SUCCESS_EXAMPLE)],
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
                description = "만남 상태상 종료 불가",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "이미 종료된 만남", value = MEETING_END_ALREADY_ENDED_EXAMPLE),
                            ExampleObject(name = "시작 전 또는 일정 조율 중인 만남", value = MEETING_END_NOT_STARTED_EXAMPLE),
                            ExampleObject(name = "작성되지 않은 로그 존재", value = MEETING_END_LOGS_INCOMPLETE_EXAMPLE),
                        ],
                    ),
                ],
            ),
            ApiResponse(responseCode = "500", ref = CommonOpenApiResponse.INTERNAL_SERVER_ERROR),
        ],
    )
    fun endMeeting(
        @Parameter(hidden = true)
        @LoginUserId
        userId: Long,
        @Parameter(description = "만남 ID", example = "7", required = true)
        @PathVariable
        meetingId: Long,
    ): ResponseEntity<CommonResponse<Nothing>>

    @Operation(
        summary = "만남 상세 조회",
        description =
            "만남 기본 정보와 종료 여부, 로그인 사용자의 수정 및 종료 권한, " +
                "Pre-log, Bill-log, Post-log의 작성 상태를 조회합니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "만남 상세 조회 성공",
                useReturnTypeSchema = true,
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        examples = [ExampleObject(value = MEETING_DETAIL_SUCCESS_EXAMPLE)],
                    ),
                ],
            ),
            ApiResponse(responseCode = "401", ref = CommonOpenApiResponse.AUTHENTICATION_REQUIRED),
            ApiResponse(
                responseCode = "403",
                description = "해당 그룹의 멤버가 아님",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "그룹 멤버가 아님", ref = CommonOpenApiExample.NOT_GROUP_MEMBER),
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
            ApiResponse(responseCode = "500", ref = CommonOpenApiResponse.INTERNAL_SERVER_ERROR),
        ],
    )
    fun getMeetingDetail(
        @Parameter(hidden = true)
        @LoginUserId
        userId: Long,
        @Parameter(description = "만남 ID", example = "7", required = true)
        @PathVariable
        meetingId: Long,
    ): ResponseEntity<CommonResponse<MeetingDetailResponse>>

    @Operation(
        summary = "만남 멤버 목록 조회",
        description =
            "해당 만남의 참여자 중 탈퇴하지 않은 그룹 멤버를 조회합니다. " +
                "요청자가 참여자이면 첫 번째로 반환하고 나머지는 그룹 멤버 ID 오름차순으로 정렬합니다. " +
                "isMe는 요청자 본인 여부이며, groupMemberId는 결제 등록의 payerMemberId 및 participantMemberId에 사용하는 ID입니다. " +
                "해당 그룹의 활성 멤버만 조회할 수 있으며, 만남에 참여하지 않은 요청자는 목록에 추가하지 않습니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "만남 멤버 목록 조회 성공",
                useReturnTypeSchema = true,
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        examples = [ExampleObject(value = MEETING_MEMBERS_SUCCESS_EXAMPLE)],
                    ),
                ],
            ),
            ApiResponse(responseCode = "401", ref = CommonOpenApiResponse.AUTHENTICATION_REQUIRED),
            ApiResponse(
                responseCode = "403",
                description = "해당 그룹의 활성 멤버가 아님",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "그룹 멤버가 아님", ref = CommonOpenApiExample.NOT_GROUP_MEMBER),
                        ],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "404",
                description = "만남을 찾을 수 없거나 이미 삭제됨",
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
            ApiResponse(responseCode = "500", ref = CommonOpenApiResponse.INTERNAL_SERVER_ERROR),
        ],
    )
    fun getMeetingMembers(
        @Parameter(hidden = true)
        @LoginUserId
        userId: Long,
        @Parameter(description = "만남 ID", example = "7", required = true)
        @PathVariable
        meetingId: Long,
    ): ResponseEntity<CommonResponse<MeetingMembersResponse>>

    @Operation(
        summary = "만남 참여자 선택 목록 조회",
        description =
            "만남 방장이 참여자 편집 화면에서 사용할 그룹 멤버 목록을 조회합니다. 종료된 만남은 조회할 수 없습니다.\n\n" +
                "- isParticipant: 현재 만남 참여 여부. true이면 체크된 상태로 표시합니다.\n" +
                "- isRemovable: 만남에서 제외할 수 있는지 여부. 방장, 만남 생성자, " +
                "Bill-log 결제·분담·정산 기록이 있는 참여자와 미참여자는 false입니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "만남 참여자 선택 목록 조회 성공",
                useReturnTypeSchema = true,
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        examples = [ExampleObject(value = MEETING_MEMBER_OPTIONS_SUCCESS_EXAMPLE)],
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
                description = "만남을 찾을 수 없거나 이미 삭제됨",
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
                description = "종료된 만남이라 참여자를 수정할 수 없음",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [ExampleObject(value = ENDED_MEETING_MEMBERS_NOT_EDITABLE_EXAMPLE)],
                    ),
                ],
            ),
            ApiResponse(responseCode = "500", ref = CommonOpenApiResponse.INTERNAL_SERVER_ERROR),
        ],
    )
    fun getMeetingMemberOptions(
        @Parameter(hidden = true)
        @LoginUserId
        userId: Long,
        @Parameter(description = "만남 ID", example = "7", required = true)
        @PathVariable
        meetingId: Long,
    ): ResponseEntity<CommonResponse<MeetingMemberOptionsResponse>>

    @Operation(
        summary = "만남 참여자 수정",
        description =
            "만남 방장이 수정 후의 참여자 전체 목록을 전달해 참여자를 일괄 수정합니다.\n\n" +
                "- 기존 참여자 중 목록에 없는 멤버는 만남에서 제외되고, 새로 포함된 멤버는 추가됩니다.\n" +
                "- 방장은 항상 참여자로 유지되므로 목록에 포함하지 않습니다.\n" +
                "- 만남 생성자와 Bill-log 결제·분담·정산 기록이 있는 참여자는 제외할 수 없습니다.\n" +
                "- 제외된 참여자의 일정 조율 응답은 함께 삭제됩니다.\n" +
                "- 추가된 멤버에게는 초대 알림, 제외된 멤버에게는 제외 알림을 전송합니다.\n" +
                "- 종료된 만남은 수정할 수 없습니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "만남 참여자 수정 성공",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [ExampleObject(value = UPDATE_MEETING_MEMBERS_SUCCESS_EXAMPLE)],
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "400",
                description = "요청값 또는 참여자 검증 실패",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "요청값 검증 실패", ref = CommonOpenApiExample.INVALID_INPUT),
                            ExampleObject(name = "그룹 멤버가 아닌 참여자", value = INVALID_PARTICIPANT_EXAMPLE),
                            ExampleObject(name = "중복 참여자", value = DUPLICATE_PARTICIPANT_EXAMPLE),
                            ExampleObject(name = "방장 포함", value = OWNER_INCLUDED_AS_PARTICIPANT_EXAMPLE),
                        ],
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
                description = "만남을 찾을 수 없거나 이미 삭제됨",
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
                description = "만남 상태 또는 참여자 기록 때문에 수정 불가",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = CommonResponse::class),
                        examples = [
                            ExampleObject(name = "종료된 만남", value = ENDED_MEETING_MEMBERS_NOT_EDITABLE_EXAMPLE),
                            ExampleObject(name = "만남 생성자 제외", value = CREATOR_CANNOT_BE_EXCLUDED_EXAMPLE),
                            ExampleObject(
                                name = "Bill-log 기록이 있는 참여자 제외",
                                value = BILL_LOG_PARTICIPANT_CANNOT_BE_EXCLUDED_EXAMPLE,
                            ),
                        ],
                    ),
                ],
            ),
            ApiResponse(responseCode = "500", ref = CommonOpenApiResponse.INTERNAL_SERVER_ERROR),
        ],
    )
    fun updateMeetingMembers(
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
                    schema = Schema(implementation = UpdateMeetingMembersRequest::class),
                    examples = [ExampleObject(value = UPDATE_MEETING_MEMBERS_REQUEST_EXAMPLE)],
                ),
            ],
        )
        @Valid
        @RequestBody
        request: UpdateMeetingMembersRequest,
    ): ResponseEntity<CommonResponse<Nothing>>
}

private const val MEETING_MEMBERS_SUCCESS_EXAMPLE =
    """{"code":"MEETING-S011","message":"만남 멤버 목록을 조회했습니다.","data":{"items":[{"groupMemberId":22,"nickname":"요청자","profileImageUrl":null,"isMe":true},{"groupMemberId":21,"nickname":"참여자","profileImageUrl":"https://example.com/profile","isMe":false}]}}"""

private const val MEETING_MEMBER_OPTIONS_SUCCESS_EXAMPLE =
    """{"code":"MEETING-S013","message":"만남 참여자 선택 목록을 조회했습니다.","data":{"items":[{"groupMemberId":22,"nickname":"방장","profileImageUrl":null,"isMe":true,"isParticipant":true,"isRemovable":false},{"groupMemberId":21,"nickname":"참여자","profileImageUrl":"https://example.com/profile","isMe":false,"isParticipant":true,"isRemovable":true},{"groupMemberId":23,"nickname":"미참여자","profileImageUrl":null,"isMe":false,"isParticipant":false,"isRemovable":false}]}}"""

private const val CREATE_FIXED_MEETING_REQUEST_EXAMPLE =
    """{"name":"광주 1박 2일","location":"서울고속버스터미널","participantMemberIds":[22,23],"schedule":{"type":"FIXED","dateRanges":[{"startDate":"2026-10-03","endDate":"2026-10-04"}]}}"""

private const val CREATE_POLL_MEETING_REQUEST_EXAMPLE =
    """{"name":"가을 여행","location":"서울고속버스터미널","participantMemberIds":[22,23],"schedule":{"type":"POLL","dateRanges":[{"startDate":"2026-10-03","endDate":"2026-10-04"},{"startDate":"2026-10-10","endDate":"2026-10-11"}]}}"""

private const val UPDATE_MEETING_REQUEST_EXAMPLE =
    """{"name":"1박 2일 광주 여행","location":"광주광역시 000 000","startDate":"2026-10-03","endDate":"2026-10-04"}"""

private const val CREATE_FIXED_MEETING_SUCCESS_EXAMPLE =
    """{"code":"MEETING-S001","message":"만남이 생성되었습니다.","data":{"meetingId":1}}"""

private const val CREATE_POLL_MEETING_SUCCESS_EXAMPLE =
    """{"code":"MEETING-S001","message":"만남이 생성되었습니다.","data":{"meetingId":2}}"""

private const val UPDATE_MEETING_SUCCESS_EXAMPLE =
    """{"code":"MEETING-S008","message":"만남이 수정되었습니다.","data":null}"""

private const val END_MEETING_SUCCESS_EXAMPLE =
    """{"code":"MEETING-S012","message":"만남을 종료했습니다.","data":null}"""

private const val MEETING_DETAIL_SUCCESS_EXAMPLE =
    """{"code":"MEETING-S006","message":"만남 상세 정보를 조회했습니다.","data":{"meetingId":7,"groupId":1,"groupName":"피놀리와 기니휘기","meetingName":"1박 2일 광주 여행","scheduleType":"FIXED","meetingStatus":"CONFIRMED","startDate":"2026-10-03","endDate":"2026-10-04","location":"광주광역시 000 000","isEnded":false,"canEditMeeting":true,"canEndMeeting":false,"logStatuses":{"preLog":"IN_PROGRESS","billLog":"NOT_STARTED","postLog":"NOT_STARTED"}}}"""

private const val INVALID_PARTICIPANT_EXAMPLE =
    """{"code":"MEETING-E001","message":"만남 참여자는 해당 그룹의 멤버여야 합니다.","data":{"fieldErrors":[],"timestamp":"2026-09-21T00:00:00Z"}}"""

private const val DUPLICATE_PARTICIPANT_EXAMPLE =
    """{"code":"MEETING-E002","message":"만남 참여자가 중복되었습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-21T00:00:00Z"}}"""

private const val CREATOR_INCLUDED_EXAMPLE =
    """{"code":"MEETING-E003","message":"만남 생성자는 참여자 목록에 포함할 수 없습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-21T00:00:00Z"}}"""

private const val PAST_MEETING_DATE_EXAMPLE =
    """{"code":"MEETING-E005","message":"과거 날짜로 만남을 생성할 수 없습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-21T00:00:00Z"}}"""

private const val INVALID_MEETING_DATE_RANGE_EXAMPLE =
    """{"code":"MEETING-E007","message":"만남 종료일은 시작일보다 빠를 수 없습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-21T00:00:00Z"}}"""

private const val DUPLICATE_CANDIDATE_DATE_RANGE_EXAMPLE =
    """{"code":"MEETING-E009","message":"중복된 후보 일정 범위가 포함되어 있습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-21T00:00:00Z"}}"""

private const val UNSETTLED_SETTLEMENT_REQUEST_EXISTS_EXAMPLE =
    """{"code":"BILL_LOG-E023","message":"아직 정산이 완료되지 않았어요","data":{"fieldErrors":[],"timestamp":"2026-09-21T00:00:00Z"}}"""

private const val MEETING_ALREADY_ENDED_EXAMPLE =
    """{"code":"MEETING-E019","message":"종료된 만남의 일정은 변경할 수 없습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-21T00:00:00Z"}}"""

private const val MEETING_DATE_NOT_CONFIRMED_EXAMPLE =
    """{"code":"MEETING-E021","message":"확정된 만남의 일정만 변경할 수 있습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-21T00:00:00Z"}}"""

private const val PAST_MEETING_DATE_SELECTION_EXAMPLE =
    """{"code":"MEETING-E022","message":"과거 날짜를 만남 일정으로 지정할 수 없습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-21T00:00:00Z"}}"""

private const val MEETING_DATE_REQUIRED_EXAMPLE =
    """{"code":"MEETING-E023","message":"확정된 만남의 시작일과 종료일은 필수입니다.","data":{"fieldErrors":[],"timestamp":"2026-09-21T00:00:00Z"}}"""

private const val MEETING_END_ALREADY_ENDED_EXAMPLE =
    """{"code":"MEETING-E026","message":"이미 종료된 만남입니다.","data":{"fieldErrors":[],"timestamp":"2026-09-21T00:00:00Z"}}"""

private const val MEETING_END_NOT_STARTED_EXAMPLE =
    """{"code":"MEETING-E027","message":"일정이 확정된 만남은 시작일부터 종료할 수 있습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-21T00:00:00Z"}}"""

private const val MEETING_END_LOGS_INCOMPLETE_EXAMPLE =
    """{"code":"MEETING-E028","message":"Pre-log, Bill-log, Post-log를 모두 작성해야 만남을 종료할 수 있습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-21T00:00:00Z"}}"""

private const val ENDED_MEETING_MEMBERS_NOT_EDITABLE_EXAMPLE =
    """{"code":"MEETING-E030","message":"종료된 만남의 참여자는 수정할 수 없습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-21T00:00:00Z"}}"""

private const val UPDATE_MEETING_MEMBERS_REQUEST_EXAMPLE =
    """{"participantMemberIds":[21,23]}"""

private const val UPDATE_MEETING_MEMBERS_SUCCESS_EXAMPLE =
    """{"code":"MEETING-S014","message":"만남 참여자를 수정했습니다.","data":null}"""

private const val OWNER_INCLUDED_AS_PARTICIPANT_EXAMPLE =
    """{"code":"MEETING-E029","message":"만남 방장은 참여자 목록에 포함할 수 없습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-21T00:00:00Z"}}"""

private const val CREATOR_CANNOT_BE_EXCLUDED_EXAMPLE =
    """{"code":"MEETING-E031","message":"만남 생성자는 만남에서 제외할 수 없습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-21T00:00:00Z"}}"""

private const val BILL_LOG_PARTICIPANT_CANNOT_BE_EXCLUDED_EXAMPLE =
    """{"code":"MEETING-E032","message":"Bill-log 기록이 있는 참여자는 만남에서 제외할 수 없습니다.","data":{"fieldErrors":[],"timestamp":"2026-09-21T00:00:00Z"}}"""
