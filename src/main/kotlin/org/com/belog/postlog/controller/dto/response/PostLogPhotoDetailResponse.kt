package org.com.belog.postlog.controller.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import org.com.belog.postlog.service.result.PostLogPhotoDetailResult
import java.time.OffsetDateTime

@Schema(description = "Post-log 사진 단건 조회 결과")
data class PostLogPhotoDetailResponse(
    @field:Schema(description = "사진 ID", example = "31")
    val photoId: Long,
    @field:Schema(description = "S3 Presigned GET URL")
    val photoUrl: String,
    @field:Schema(description = "UTC 오프셋을 포함한 사진 촬영 시각", example = "2026-09-28T14:37:21+09:00")
    val capturedAt: OffsetDateTime,
    @field:Schema(description = "전체 좋아요 수", example = "3")
    val likeCount: Long,
    @field:Schema(description = "로그인 사용자의 좋아요 여부", example = "true")
    val likedByMe: Boolean,
) {
    companion object {
        fun from(result: PostLogPhotoDetailResult): PostLogPhotoDetailResponse =
            PostLogPhotoDetailResponse(
                photoId = result.photoId,
                photoUrl = result.photoUrl,
                capturedAt = result.capturedAt,
                likeCount = result.likeCount,
                likedByMe = result.likedByMe,
            )
    }
}
