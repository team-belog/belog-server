package org.com.belog.postlog.service.result

import java.time.OffsetDateTime

data class PostLogPhotoDetailResult(
    val photoId: Long,
    val photoUrl: String,
    val capturedAt: OffsetDateTime,
    val likeCount: Long,
    val likedByMe: Boolean,
)
