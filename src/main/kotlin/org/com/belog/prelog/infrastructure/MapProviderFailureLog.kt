package org.com.belog.prelog.infrastructure

import org.com.belog.global.error.typeChain
import org.com.belog.prelog.domain.MapProvider
import org.slf4j.Logger

enum class MapProviderFailure {
    API_KEY_MISSING,
    REQUEST_FAILED,
    UNEXPECTED_STATUS,
    INVALID_REDIRECT,
    INVALID_BODY,
    PLACE_METADATA_MISSING,
    COORDINATES_MISSING,
}

fun Logger.warnMapProviderFailure(
    provider: MapProvider,
    failure: MapProviderFailure,
    status: Int? = null,
    cause: Throwable? = null,
) {
    val event =
        atWarn()
            .addKeyValue("map_provider", provider.name)
            .addKeyValue("map_failure", failure.name)
    status?.let { event.addKeyValue("provider_http_status", it) }
    cause?.let { event.addKeyValue("cause_types", it.typeChain()) }
    event.log("Map provider lookup failed")
}
