package org.com.belog.user.service.event

import org.com.belog.user.domain.SocialProvider
import java.time.Instant

data class UserSignedUpEvent(
    val userId: Long,
    val provider: SocialProvider,
    val signedUpAt: Instant,
)
