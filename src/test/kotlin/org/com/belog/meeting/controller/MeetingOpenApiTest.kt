package org.com.belog.meeting.controller

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MeetingOpenApiTest {
    @Autowired
    private lateinit var mockMvc: MockMvc

    @Test
    fun `미응답자 리마인드 API의 204 응답 문서에는 본문 스키마가 없다`() {
        mockMvc
            .perform(get("/v3/api-docs"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.paths['$REMINDER_PATH'].post.responses['204']").exists())
            .andExpect(jsonPath("$.paths['$REMINDER_PATH'].post.responses['204'].content").doesNotExist())
    }

    @Test
    fun `만남 삭제 API의 204 응답 문서에는 본문 스키마가 없다`() {
        mockMvc
            .perform(get("/v3/api-docs"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.paths['$MEETING_PATH'].delete.responses['204']").exists())
            .andExpect(jsonPath("$.paths['$MEETING_PATH'].delete.responses['204'].content").doesNotExist())
    }

    @Test
    fun `장소 계획 추가 API의 403 응답 문서는 기존 예시 이름으로 공통 권한 오류를 참조한다`() {
        val examples = "$.paths['$ADD_PLAN_PATH'].post.responses['403'].content['application/json'].examples"

        mockMvc
            .perform(get("/v3/api-docs"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$examples['그룹 멤버가 아님']['\$ref']").value("#/components/examples/NotGroupMember"))
            .andExpect(jsonPath("$examples['만남 참여자가 아님']['\$ref']").value("#/components/examples/NotMeetingParticipant"))
    }

    @Test
    fun `만남 삭제 API의 403 응답 문서는 공통 방장 권한 오류를 참조한다`() {
        val examples = "$.paths['$MEETING_PATH'].delete.responses['403'].content['application/json'].examples"

        mockMvc
            .perform(get("/v3/api-docs"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$examples['만남 방장이 아님']['\$ref']").value("#/components/examples/NotMeetingOwner"))
    }

    @Test
    fun `공통 권한 오류 예시의 본문은 실제 오류 응답 형식과 일치한다`() {
        val examples =
            mapOf(
                "NotGroupMember" to ("GROUP-E013" to "그룹 멤버만 접근할 수 있습니다."),
                "NotMeetingParticipant" to ("MEETING-E011" to "해당 만남의 참여자가 아닙니다."),
                "NotMeetingOwner" to ("MEETING-E018" to "만남 방장만 만남을 관리할 수 있습니다."),
            )
        val result = mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk)

        examples.forEach { (name, error) ->
            val (code, message) = error
            val body = "$.components.examples.$name.value"
            result
                .andExpect(jsonPath("$body.code").value(code))
                .andExpect(jsonPath("$body.message").value(message))
                .andExpect(jsonPath("$body.data.fieldErrors").isArray)
                .andExpect(jsonPath("$body.data.fieldErrors").isEmpty)
                .andExpect(jsonPath("$body.data.timestamp").isString)
        }
    }

    companion object {
        private const val REMINDER_PATH = "/api/v1/meetings/{meetingId}/date-poll/reminders"
        private const val MEETING_PATH = "/api/v1/meetings/{meetingId}"
        private const val ADD_PLAN_PATH = "/api/v1/meetings/{meetingId}/pre-log/plans"
    }
}
