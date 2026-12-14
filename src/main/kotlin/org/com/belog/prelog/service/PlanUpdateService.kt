package org.com.belog.prelog.service

import org.com.belog.global.error.BusinessException
import org.com.belog.group.service.GroupMemberFinder
import org.com.belog.prelog.code.PreLogErrorCode
import org.com.belog.prelog.domain.LocationResolutionStatus
import org.com.belog.prelog.domain.Plan
import org.com.belog.prelog.domain.PlanCategory
import org.com.belog.prelog.domain.PlanType
import org.com.belog.prelog.repository.PlanRepository
import org.com.belog.prelog.service.result.PlanLocationResolution
import org.com.belog.prelog.service.result.applyLocationResolution
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate

@Service
class PlanUpdateService(
    private val planRepository: PlanRepository,
    private val groupMemberFinder: GroupMemberFinder,
    private val planLocationService: PlanLocationService,
    transactionManager: PlatformTransactionManager,
) {
    private val transactionTemplate = TransactionTemplate(transactionManager)

    fun updatePlan(
        planId: Long,
        userId: Long,
        category: PlanCategory,
        title: String,
        url: String?,
        content: String?,
    ): Plan {
        val attempt =
            checkNotNull(
                transactionTemplate.execute {
                    tryUpdatePlan(planId, userId, category, title, url, content)
                },
            )
        val lookup = attempt.locationLookup ?: return attempt.plan

        val resolution = planLocationService.resolveLocation(checkNotNull(url))
        return checkNotNull(
            transactionTemplate.execute {
                tryUpdatePlan(
                    planId,
                    userId,
                    category,
                    title,
                    url,
                    content,
                    resolution,
                    retryFailedLocation = lookup == LocationLookup.RETRY_FAILED,
                )
            },
        ).plan
    }

    private fun tryUpdatePlan(
        planId: Long,
        userId: Long,
        category: PlanCategory,
        title: String,
        url: String?,
        content: String?,
        locationResolution: PlanLocationResolution? = null,
        retryFailedLocation: Boolean = false,
    ): UpdateAttempt {
        val plan =
            planRepository.findActiveByIdForUpdate(planId)
                ?: throw BusinessException(PreLogErrorCode.PLAN_NOT_FOUND)
        val groupMember = groupMemberFinder.findActiveMember(plan.meeting.group, userId)
        if (!plan.isCreatedBy(groupMember)) {
            throw BusinessException(PreLogErrorCode.PLAN_UPDATE_FORBIDDEN)
        }

        try {
            when (plan.type) {
                PlanType.MEMO -> {
                    if (content == null || url != null) {
                        throw BusinessException(PreLogErrorCode.PLAN_UPDATE_TYPE_MISMATCH)
                    }
                    plan.updateMemo(category = category, title = title, content = content)
                }

                PlanType.LOCATION -> {
                    if (url == null || content != null) {
                        throw BusinessException(PreLogErrorCode.PLAN_UPDATE_TYPE_MISMATCH)
                    }

                    val urlChanged = plan.url != Plan.normalizeUrl(url)
                    val locationFailed = plan.locationStatus == LocationResolutionStatus.FAILED
                    if (locationResolution == null && (urlChanged || locationFailed)) {
                        Plan.normalizeTitle(title)
                        val lookup = if (urlChanged) LocationLookup.NEW_URL else LocationLookup.RETRY_FAILED
                        return UpdateAttempt(plan, lookup)
                    }

                    plan.updateLocation(category = category, title = title, url = url)
                    val retrySucceeded = retryFailedLocation && locationFailed && locationResolution is PlanLocationResolution.Resolved
                    if (urlChanged || retrySucceeded) {
                        plan.applyLocationResolution(checkNotNull(locationResolution))
                    }
                }
            }
        } catch (exception: IllegalArgumentException) {
            throw BusinessException(PreLogErrorCode.INVALID_PLAN, exception)
        }

        return UpdateAttempt(plan)
    }

    private data class UpdateAttempt(
        val plan: Plan,
        val locationLookup: LocationLookup? = null,
    )

    private enum class LocationLookup {
        NEW_URL,
        RETRY_FAILED,
    }
}
