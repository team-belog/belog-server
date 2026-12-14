package org.com.belog.prelog.service.result

import org.com.belog.prelog.domain.MapProvider
import org.com.belog.prelog.domain.Plan
import org.com.belog.prelog.domain.PlanLocation

sealed interface PlanLocationResolution {
    data object NotApplicable : PlanLocationResolution

    data class Resolved(
        val location: PlanLocation,
    ) : PlanLocationResolution

    data object Failed : PlanLocationResolution

    data class ProviderFailed(
        val provider: MapProvider,
        val externalPlaceId: String? = null,
        val placeName: String? = null,
        val address: String? = null,
    ) : PlanLocationResolution
}

internal fun Plan.applyLocationResolution(resolution: PlanLocationResolution) {
    when (resolution) {
        PlanLocationResolution.NotApplicable -> Unit
        is PlanLocationResolution.Resolved -> resolveLocation(resolution.location)
        PlanLocationResolution.Failed -> failLocationResolution()
        is PlanLocationResolution.ProviderFailed ->
            failLocationResolution(
                provider = resolution.provider,
                externalPlaceId = resolution.externalPlaceId,
                placeName = resolution.placeName,
                address = resolution.address,
            )
    }
}
