package org.com.belog.meeting.repository

import org.com.belog.meeting.domain.MeetingAvailableDate
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface MeetingAvailableDateRepository : JpaRepository<MeetingAvailableDate, Long> {
    @Query(
        """
        SELECT availableDate
        FROM MeetingAvailableDate availableDate
        JOIN FETCH availableDate.response response
        JOIN FETCH response.participant participant
        JOIN FETCH availableDate.candidateDateRange candidate
        WHERE response.meeting.id = :meetingId
        ORDER BY participant.id ASC, candidate.createdAt ASC, candidate.id ASC
        """,
    )
    fun findAllWithResponseParticipantAndCandidateByMeetingId(
        @Param("meetingId") meetingId: Long,
    ): List<MeetingAvailableDate>

    @Modifying
    @Query(
        """
        DELETE FROM MeetingAvailableDate availableDate
        WHERE availableDate.candidateDateRange.id IN :candidateIds
        """,
    )
    fun deleteAllByCandidateDateRangeIdIn(
        @Param("candidateIds") candidateIds: Collection<Long>,
    ): Int

    @Modifying
    @Query(
        """
        DELETE FROM MeetingAvailableDate availableDate
        WHERE availableDate.response.id IN (
            SELECT response.id
            FROM MeetingScheduleResponse response
            WHERE response.participant.id IN :participantIds
        )
        """,
    )
    fun deleteAllByResponseParticipantIdIn(
        @Param("participantIds") participantIds: Collection<Long>,
    ): Int
}
