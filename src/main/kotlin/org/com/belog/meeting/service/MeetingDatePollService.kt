package org.com.belog.meeting.service

import org.com.belog.global.error.BusinessException
import org.com.belog.global.time.currentBusinessDate
import org.com.belog.meeting.code.MeetingErrorCode
import org.com.belog.meeting.domain.Meeting
import org.com.belog.meeting.domain.MeetingAvailableDate
import org.com.belog.meeting.domain.MeetingCandidateDateRange
import org.com.belog.meeting.domain.MeetingDateRange
import org.com.belog.meeting.domain.MeetingParticipant
import org.com.belog.meeting.domain.MeetingScheduleResponse
import org.com.belog.meeting.domain.MeetingScheduleType
import org.com.belog.meeting.domain.MeetingStatus
import org.com.belog.meeting.repository.MeetingAvailableDateRepository
import org.com.belog.meeting.repository.MeetingCandidateDateRangeRepository
import org.com.belog.meeting.repository.MeetingParticipantRepository
import org.com.belog.meeting.repository.MeetingRepository
import org.com.belog.meeting.repository.MeetingScheduleResponseRepository
import org.com.belog.meeting.service.command.MeetingNotificationCommands
import org.com.belog.meeting.service.result.CandidateDatePollResult
import org.com.belog.meeting.service.result.CandidateDateRangeResult
import org.com.belog.meeting.service.result.DatePollMemberResult
import org.com.belog.meeting.service.result.MeetingDatePollResult
import org.com.belog.meeting.service.result.MeetingDatePollResults
import org.com.belog.notification.service.NotificationService
import org.com.belog.postlog.repository.PostLogTicketRepository
import org.com.belog.user.service.UserService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.util.UUID

@Service
class MeetingDatePollService(
    private val meetingRepository: MeetingRepository,
    private val meetingParticipantRepository: MeetingParticipantRepository,
    private val meetingCandidateDateRangeRepository: MeetingCandidateDateRangeRepository,
    private val meetingScheduleResponseRepository: MeetingScheduleResponseRepository,
    private val meetingAvailableDateRepository: MeetingAvailableDateRepository,
    private val userService: UserService,
    private val postLogTicketRepository: PostLogTicketRepository,
    private val notificationService: NotificationService,
    private val clock: Clock,
) {
    @Transactional(readOnly = true)
    fun getDatePoll(
        meetingId: Long,
        userId: Long,
    ): MeetingDatePollResult {
        val participant = findParticipant(meetingId, userId)
        val meeting = participant.meeting
        validateDatePollMeeting(meeting)

        val candidateDateRanges = meetingCandidateDateRangeRepository.findAllByMeetingIdOrderByDate(meetingId)

        return MeetingDatePollResult(
            meetingId = requireNotNull(meeting.id),
            status = meeting.status,
            candidateDateRanges =
                candidateDateRanges.map { candidate ->
                    CandidateDateRangeResult(
                        id = requireNotNull(candidate.id),
                        startDate = candidate.startDate,
                        endDate = candidate.endDate,
                    )
                },
        )
    }

    @Transactional(readOnly = true)
    fun getDatePollResults(
        meetingId: Long,
        userId: Long,
    ): MeetingDatePollResults {
        val participants = meetingParticipantRepository.findAllWithMemberAndUserByMeetingId(meetingId)
        if (participants.none { participant -> participant.groupMember.user.id == userId }) {
            throwParticipantLookupException(meetingId)
        }

        val meeting = participants.first().meeting
        validateDatePollMeeting(meeting)

        val candidates = meetingCandidateDateRangeRepository.findAllByMeetingIdOrderByDate(meetingId)
        val responses = meetingScheduleResponseRepository.findAllWithParticipantByMeetingId(meetingId)
        val availableDates = meetingAvailableDateRepository.findAllWithResponseParticipantAndCandidateByMeetingId(meetingId)

        val creatorParticipant =
            participants.first { participant -> meeting.isCreatedBy(participant.groupMember) }
        val creatorParticipantId = requireNotNull(creatorParticipant.id)
        val respondedParticipantIds =
            responses.mapTo(mutableSetOf()) { response -> requireNotNull(response.participant.id) }
        val selectedParticipantIdsByCandidateId =
            availableDates.groupBy(
                keySelector = { availableDate -> requireNotNull(availableDate.candidateDateRange.id) },
                valueTransform = { availableDate -> requireNotNull(availableDate.response.participant.id) },
            )

        val memberByParticipantId =
            participants.associate { participant ->
                requireNotNull(participant.id) to participant.toMemberResult()
            }

        val candidateResults =
            candidates
                .map { candidate ->
                    val selectedParticipantIds = selectedParticipantIdsByCandidateId[requireNotNull(candidate.id)].orEmpty().toSet()
                    val availableParticipantIds = selectedParticipantIds + creatorParticipantId
                    val unavailableParticipantIds = respondedParticipantIds - selectedParticipantIds

                    CandidateDatePollResult(
                        candidateDateRangeId = requireNotNull(candidate.id),
                        startDate = candidate.startDate,
                        endDate = candidate.endDate,
                        rank = 0,
                        availableCount = availableParticipantIds.size,
                        availableMembers =
                            participants
                                .mapNotNull { participant ->
                                    memberByParticipantId[requireNotNull(participant.id)]
                                        ?.takeIf { requireNotNull(participant.id) in availableParticipantIds }
                                },
                        unavailableMembers =
                            participants
                                .mapNotNull { participant ->
                                    memberByParticipantId[requireNotNull(participant.id)]
                                        ?.takeIf { requireNotNull(participant.id) in unavailableParticipantIds }
                                },
                    )
                }.sortedByDescending(CandidateDatePollResult::availableCount)
                .mapIndexed { index, result -> result.copy(rank = index + 1) }

        return MeetingDatePollResults(
            meetingId = requireNotNull(meeting.id),
            totalParticipantCount = participants.size,
            respondedParticipantCount = respondedParticipantIds.size + 1,
            candidateDateResults = candidateResults,
        )
    }

    @Transactional
    fun editDatePollCandidates(
        meetingId: Long,
        userId: Long,
        candidateDateRanges: List<MeetingDateRange>,
    ) {
        val meeting = findMeetingForUpdate(meetingId)
        if (meeting.createdBy.user.id != userId) {
            throw BusinessException(MeetingErrorCode.NOT_DATE_POLL_CREATOR)
        }
        validateDatePollMeeting(meeting)
        if (meeting.status != MeetingStatus.SCHEDULING) {
            throw BusinessException(MeetingErrorCode.DATE_POLL_CANDIDATES_NOT_EDITABLE)
        }

        val currentDate = clock.currentBusinessDate()
        validateCandidateDateRanges(candidateDateRanges, currentDate, MeetingErrorCode.PAST_MEETING_DATE_SELECTION)

        val existingByDate =
            meetingCandidateDateRangeRepository
                .findAllByMeetingIdOrderByDate(meetingId)
                .associateBy { candidate -> MeetingDateRange(candidate.startDate, candidate.endDate) }
        val requestedDates = candidateDateRanges.toSet()
        val removedCandidates = (existingByDate - requestedDates).values
        if (removedCandidates.isNotEmpty()) {
            val removedIds = removedCandidates.map { candidate -> requireNotNull(candidate.id) }
            meetingAvailableDateRepository.deleteAllByCandidateDateRangeIdIn(removedIds)
            meetingCandidateDateRangeRepository.deleteAllByIdInBatch(removedIds)
        }

        val addedDates = requestedDates - existingByDate.keys
        meetingCandidateDateRangeRepository.saveAll(
            addedDates.map { dateRange -> MeetingCandidateDateRange.create(meeting, dateRange, currentDate) },
        )
    }

    @Transactional
    fun respondDatePoll(
        meetingId: Long,
        userId: Long,
        candidateDateRangeIds: List<Long>,
    ) {
        val meeting = findMeetingForUpdate(meetingId)
        val participant = findParticipantForUpdate(meetingId, userId)
        validateDatePollMeeting(meeting)
        if (meeting.isCreatedBy(participant.groupMember)) {
            throw BusinessException(MeetingErrorCode.CREATOR_CANNOT_RESPOND_DATE_POLL)
        }
        if (meeting.status != MeetingStatus.SCHEDULING) {
            throw BusinessException(MeetingErrorCode.DATE_POLL_NOT_SCHEDULING)
        }

        if (candidateDateRangeIds.distinct().size != candidateDateRangeIds.size) {
            throw BusinessException(MeetingErrorCode.DUPLICATE_AVAILABLE_DATE)
        }

        val selectedCandidates =
            if (candidateDateRangeIds.isEmpty()) {
                emptyList()
            } else {
                meetingCandidateDateRangeRepository.findAllByMeetingIdAndIdIn(
                    meetingId = meetingId,
                    candidateDateRangeIds = candidateDateRangeIds,
                )
            }
        if (selectedCandidates.size != candidateDateRangeIds.size) {
            throw BusinessException(MeetingErrorCode.INVALID_AVAILABLE_DATE)
        }

        val participantId = requireNotNull(participant.id)
        val existingResponse = meetingScheduleResponseRepository.findByMeetingIdAndParticipantIdForUpdate(meetingId, participantId)
        val respondedAt = Instant.now(clock)
        val response =
            if (existingResponse == null) {
                meetingScheduleResponseRepository.save(
                    MeetingScheduleResponse.create(
                        meeting = meeting,
                        participant = participant,
                        respondedAt = respondedAt,
                    ),
                )
            } else {
                meetingAvailableDateRepository.deleteAllByResponseParticipantIdIn(listOf(participantId))
                existingResponse.resubmit(respondedAt)
                existingResponse
            }
        meetingAvailableDateRepository.saveAll(
            selectedCandidates.map { candidate -> MeetingAvailableDate.create(response, candidate) },
        )
        if (existingResponse == null) {
            notifyOwnerOfResponse(meeting, participant, userId)
        }
    }

    @Transactional
    fun remindUnrespondedParticipants(
        meetingId: Long,
        userId: Long,
    ) {
        val meeting = findMeetingForUpdate(meetingId)
        if (meeting.owner.user.id != userId) {
            throw BusinessException(MeetingErrorCode.NOT_MEETING_OWNER)
        }
        validateDatePollMeeting(meeting)
        if (meeting.status != MeetingStatus.SCHEDULING) {
            throw BusinessException(MeetingErrorCode.MEETING_DATE_NOT_SCHEDULING)
        }
        val remindedAt = Instant.now(clock)
        if (!meeting.isDatePollReminderCooldownElapsed(remindedAt)) {
            throw BusinessException(MeetingErrorCode.DATE_POLL_REMINDER_TOO_FREQUENT)
        }

        val unrespondedParticipants = meetingParticipantRepository.findAllUnrespondedActiveWithUserByMeetingId(meetingId)
        if (unrespondedParticipants.isEmpty()) {
            throw BusinessException(MeetingErrorCode.DATE_POLL_REMINDER_TARGET_NOT_FOUND)
        }

        meeting.remindDatePoll(remindedAt)
        val reminderId = UUID.randomUUID()
        notificationService.createAll(
            unrespondedParticipants.map { participant ->
                MeetingNotificationCommands.datePollReminder(
                    meetingId = meetingId,
                    recipientUserId = requireNotNull(participant.groupMember.user.id),
                    ownerUserId = userId,
                    remindedAt = remindedAt,
                    reminderId = reminderId,
                )
            },
        )
    }

    @Transactional
    fun confirmMeetingDate(
        meetingId: Long,
        userId: Long,
        candidateDateRangeId: Long,
    ): Boolean {
        val meeting = findMeetingForUpdate(meetingId)
        if (meeting.owner.user.id != userId) {
            throw BusinessException(MeetingErrorCode.NOT_MEETING_OWNER)
        }
        validateDatePollMeeting(meeting)

        val candidateDateRange =
            meetingCandidateDateRangeRepository.findByMeetingIdAndId(
                meetingId = meetingId,
                candidateDateRangeId = candidateDateRangeId,
            ) ?: throw BusinessException(MeetingErrorCode.INVALID_AVAILABLE_DATE)

        if (
            meeting.status == MeetingStatus.CONFIRMED &&
            meeting.startDate == candidateDateRange.startDate &&
            meeting.endDate == candidateDateRange.endDate
        ) {
            return false
        }
        if (meeting.status != MeetingStatus.SCHEDULING) {
            throw BusinessException(MeetingErrorCode.MEETING_DATE_NOT_SCHEDULING)
        }

        val currentDate = clock.currentBusinessDate()
        if (candidateDateRange.startDate.isBefore(currentDate)) {
            throw BusinessException(MeetingErrorCode.PAST_MEETING_DATE_SELECTION)
        }

        val confirmed =
            meeting.confirmDate(
                candidateDateRange = candidateDateRange,
                confirmedAt = Instant.now(clock),
                currentDate = currentDate,
            )
        if (confirmed) {
            val confirmedDateRange = MeetingDateRange(candidateDateRange.startDate, candidateDateRange.endDate)
            postLogTicketRepository.findAllBySourceMeetingId(meetingId).forEach { ticket ->
                ticket.updateMeetingDates(confirmedDateRange)
            }
            notifyParticipantsOfConfirmedDate(
                meetingId = meetingId,
                ownerUserId = userId,
                confirmedDateRange = confirmedDateRange,
            )
        }
        return confirmed
    }

    private fun notifyParticipantsOfConfirmedDate(
        meetingId: Long,
        ownerUserId: Long,
        confirmedDateRange: MeetingDateRange,
    ) {
        val recipientUserIds =
            meetingParticipantRepository
                .findAllWithMemberAndUserByMeetingId(meetingId)
                .map { participant -> participant.groupMember }
                .filter { groupMember -> groupMember.isActive }
                .map { groupMember -> requireNotNull(groupMember.user.id) }
                .filter { recipientUserId -> recipientUserId != ownerUserId }

        notificationService.createAll(
            recipientUserIds.map { recipientUserId ->
                MeetingNotificationCommands.meetingDateConfirmed(
                    meetingId = meetingId,
                    recipientUserId = recipientUserId,
                    ownerUserId = ownerUserId,
                    confirmedDateRange = confirmedDateRange,
                )
            },
        )
    }

    private fun notifyOwnerOfResponse(
        meeting: Meeting,
        participant: MeetingParticipant,
        responderUserId: Long,
    ) {
        if (meeting.isOwnedBy(participant.groupMember)) {
            return
        }

        notificationService.create(
            MeetingNotificationCommands.datePollResponded(
                meetingId = requireNotNull(meeting.id),
                responseParticipantId = requireNotNull(participant.id),
                recipientUserId = requireNotNull(meeting.owner.user.id),
                responderUserId = responderUserId,
                responderNickname = userService.resolveDisplayNickname(participant.groupMember.user),
            ),
        )
    }

    private fun findParticipant(
        meetingId: Long,
        userId: Long,
    ): MeetingParticipant =
        meetingParticipantRepository.findByMeetingIdAndGroupMemberUserId(meetingId, userId)
            ?: throwParticipantLookupException(meetingId)

    private fun findMeetingForUpdate(meetingId: Long): Meeting =
        meetingRepository.findByIdForUpdate(meetingId)
            ?: throw BusinessException(MeetingErrorCode.MEETING_NOT_FOUND)

    private fun findParticipantForUpdate(
        meetingId: Long,
        userId: Long,
    ): MeetingParticipant =
        meetingParticipantRepository.findByMeetingIdAndUserIdForUpdate(meetingId, userId)
            ?: throwParticipantLookupException(meetingId)

    private fun throwParticipantLookupException(meetingId: Long): Nothing {
        if (!meetingRepository.existsByIdAndDeletedAtIsNull(meetingId)) {
            throw BusinessException(MeetingErrorCode.MEETING_NOT_FOUND)
        }
        throw BusinessException(MeetingErrorCode.NOT_MEETING_PARTICIPANT)
    }

    private fun validateDatePollMeeting(meeting: Meeting) {
        if (meeting.scheduleType != MeetingScheduleType.POLL) {
            throw BusinessException(MeetingErrorCode.NOT_DATE_POLL_MEETING)
        }
    }

    private fun MeetingParticipant.toMemberResult(): DatePollMemberResult =
        DatePollMemberResult(
            groupMemberId = requireNotNull(groupMember.id),
            nickname = userService.resolveDisplayNickname(groupMember.user),
        )
}
