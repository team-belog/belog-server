package org.com.belog.global.openapi

object CommonOpenApiExample {
    private const val COMPONENT_EXAMPLE_PREFIX = "#/components/examples"

    internal const val INVALID_INPUT_NAME = "InvalidInput"
    internal const val INVALID_REQUEST_BODY_NAME = "InvalidRequestBody"
    internal const val NOT_GROUP_MEMBER_NAME = "NotGroupMember"
    internal const val NOT_MEETING_PARTICIPANT_NAME = "NotMeetingParticipant"
    internal const val NOT_MEETING_OWNER_NAME = "NotMeetingOwner"
    internal const val MEETING_NOT_FOUND_NAME = "MeetingNotFound"
    internal const val USER_NOT_FOUND_NAME = "UserNotFound"
    internal const val GROUP_NOT_FOUND_NAME = "GroupNotFound"

    const val INVALID_INPUT = "$COMPONENT_EXAMPLE_PREFIX/$INVALID_INPUT_NAME"
    const val INVALID_REQUEST_BODY = "$COMPONENT_EXAMPLE_PREFIX/$INVALID_REQUEST_BODY_NAME"
    const val NOT_GROUP_MEMBER = "$COMPONENT_EXAMPLE_PREFIX/$NOT_GROUP_MEMBER_NAME"
    const val NOT_MEETING_PARTICIPANT = "$COMPONENT_EXAMPLE_PREFIX/$NOT_MEETING_PARTICIPANT_NAME"
    const val NOT_MEETING_OWNER = "$COMPONENT_EXAMPLE_PREFIX/$NOT_MEETING_OWNER_NAME"
    const val MEETING_NOT_FOUND = "$COMPONENT_EXAMPLE_PREFIX/$MEETING_NOT_FOUND_NAME"
    const val USER_NOT_FOUND = "$COMPONENT_EXAMPLE_PREFIX/$USER_NOT_FOUND_NAME"
    const val GROUP_NOT_FOUND = "$COMPONENT_EXAMPLE_PREFIX/$GROUP_NOT_FOUND_NAME"
}
