package org.com.belog.prelog.controller.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import org.com.belog.prelog.domain.PlanCategory
import org.com.belog.prelog.domain.PlanType
import org.com.belog.prelog.service.result.PlanDetailResult

@Schema(description = "Pre-log 계획 상세 조회 결과")
data class PlanDetailResponse(
    @field:Schema(description = "계획 ID", example = "12")
    val planId: Long,
    @field:Schema(description = "계획 유형", example = "MEMO")
    val type: PlanType,
    @field:Schema(description = "계획 카테고리", example = "OTHER")
    val category: PlanCategory,
    @field:Schema(description = "계획 제목", example = "준비물")
    val title: String,
    @field:Schema(description = "장소 계획의 링크. 메모 계획이면 null", nullable = true)
    val url: String?,
    @field:Schema(description = "메모 본문 전체. 장소 계획이면 null", example = "우산 챙기기", nullable = true)
    val content: String?,
    @field:Schema(description = "로그인 사용자가 계획 작성자인 경우에만 true인 수정 권한 여부", example = "true")
    val canEdit: Boolean,
) {
    companion object {
        fun from(result: PlanDetailResult): PlanDetailResponse =
            PlanDetailResponse(
                planId = result.planId,
                type = result.type,
                category = result.category,
                title = result.title,
                url = result.url,
                content = result.content,
                canEdit = result.canEdit,
            )
    }
}
