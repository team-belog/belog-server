package org.com.belog.meeting.service

import org.com.belog.global.error.BusinessException
import org.com.belog.meeting.code.MeetingErrorCode
import org.com.belog.meeting.domain.MeetingCandidateDateRange
import org.com.belog.meeting.domain.MeetingDateRange
import java.time.LocalDate

internal fun validateCandidateDateRanges(
    candidateDateRanges: List<MeetingDateRange>,
    currentDate: LocalDate,
    pastDateError: MeetingErrorCode,
) {
    if (candidateDateRanges.size !in MeetingCandidateDateRange.MIN_COUNT..MeetingCandidateDateRange.MAX_COUNT) {
        throw BusinessException(MeetingErrorCode.INVALID_CANDIDATE_DATE_RANGE_COUNT)
    }
    if (candidateDateRanges.distinct().size != candidateDateRanges.size) {
        throw BusinessException(MeetingErrorCode.DUPLICATE_CANDIDATE_DATE_RANGE)
    }
    if (candidateDateRanges.any { it.startDate.isBefore(currentDate) }) {
        throw BusinessException(pastDateError)
    }
}
