package org.com.belog.global.openapi

object CommonOpenApiExample {
    private const val COMPONENT_EXAMPLE_PREFIX = "#/components/examples"

    internal const val INVALID_INPUT_NAME = "InvalidInput"
    internal const val INVALID_REQUEST_BODY_NAME = "InvalidRequestBody"
    internal const val NOT_GROUP_MEMBER_NAME = "NotGroupMember"
    internal const val NOT_MEETING_PARTICIPANT_NAME = "NotMeetingParticipant"
    internal const val NOT_MEETING_OWNER_NAME = "NotMeetingOwner"

    const val INVALID_INPUT = "$COMPONENT_EXAMPLE_PREFIX/$INVALID_INPUT_NAME"
    const val INVALID_REQUEST_BODY = "$COMPONENT_EXAMPLE_PREFIX/$INVALID_REQUEST_BODY_NAME"
    const val NOT_GROUP_MEMBER = "$COMPONENT_EXAMPLE_PREFIX/$NOT_GROUP_MEMBER_NAME"
    const val NOT_MEETING_PARTICIPANT = "$COMPONENT_EXAMPLE_PREFIX/$NOT_MEETING_PARTICIPANT_NAME"
    const val NOT_MEETING_OWNER = "$COMPONENT_EXAMPLE_PREFIX/$NOT_MEETING_OWNER_NAME"
}
