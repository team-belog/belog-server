package org.com.belog.prelog.service.result

import org.com.belog.prelog.domain.PlanCategory
import org.com.belog.prelog.domain.PlanType

data class PlanDetailResult(
    val planId: Long,
    val type: PlanType,
    val category: PlanCategory,
    val title: String,
    val url: String?,
    val content: String?,
    val canEdit: Boolean,
)
