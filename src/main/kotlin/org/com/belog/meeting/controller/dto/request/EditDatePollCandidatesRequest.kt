package org.com.belog.meeting.controller.dto.request

import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import io.swagger.v3.oas.annotations.media.ArraySchema
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.Valid
import jakarta.validation.constraints.Size
import org.com.belog.meeting.domain.MeetingCandidateDateRange

@Schema(description = "만남 날짜 후보 수정 요청")
data class EditDatePollCandidatesRequest(
    @param:JsonSetter(contentNulls = Nulls.FAIL)
    @field:Valid
    @field:Size(
        min = MeetingCandidateDateRange.MIN_COUNT,
        max = MeetingCandidateDateRange.MAX_COUNT,
        message = "날짜 후보는 ${MeetingCandidateDateRange.MIN_COUNT}개 이상 ${MeetingCandidateDateRange.MAX_COUNT}개 이하여야 합니다.",
    )
    @field:ArraySchema(
        arraySchema = Schema(description = "수정 후의 전체 날짜 후보 목록", requiredMode = Schema.RequiredMode.REQUIRED),
        schema = Schema(implementation = MeetingDateRangeRequest::class),
        minItems = MeetingCandidateDateRange.MIN_COUNT,
        maxItems = MeetingCandidateDateRange.MAX_COUNT,
        uniqueItems = true,
    )
    val dateRanges: List<MeetingDateRangeRequest>,
)
