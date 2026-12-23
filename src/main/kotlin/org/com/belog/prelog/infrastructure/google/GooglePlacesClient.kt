package org.com.belog.prelog.infrastructure.google

import org.com.belog.prelog.config.GoogleMapsConfig
import org.com.belog.prelog.config.GoogleMapsProperties
import org.com.belog.prelog.domain.MapProvider
import org.com.belog.prelog.infrastructure.MapProviderFailure
import org.com.belog.prelog.infrastructure.warnMapProviderFailure
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.RestClientResponseException
import java.math.BigDecimal

@Component
class GooglePlacesClient(
    @Qualifier(GoogleMapsConfig.GOOGLE_PLACES_REST_CLIENT) private val restClient: RestClient,
    private val properties: GoogleMapsProperties,
) {
    fun getPlace(placeId: String): GooglePlace? {
        if (properties.apiKey.isBlank()) {
            log.warnMapProviderFailure(MapProvider.GOOGLE, MapProviderFailure.API_KEY_MISSING)
            return null
        }

        return try {
            restClient
                .get()
                .uri { uriBuilder ->
                    uriBuilder
                        .pathSegment("v1", "places", placeId)
                        .queryParam("languageCode", LANGUAGE_CODE)
                        .queryParam("regionCode", REGION_CODE)
                        .build()
                }.header("X-Goog-Api-Key", properties.apiKey)
                .header("X-Goog-FieldMask", "id,displayName,formattedAddress,location")
                .retrieve()
                .body(GooglePlaceResponse::class.java)
                ?.toGooglePlace()
        } catch (exception: RestClientException) {
            log.warnMapProviderFailure(
                provider = MapProvider.GOOGLE,
                failure = MapProviderFailure.REQUEST_FAILED,
                status = (exception as? RestClientResponseException)?.statusCode?.value(),
                cause = exception,
            )
            null
        }
    }

    fun searchPlace(
        placeName: String,
        coordinates: GoogleMapCoordinates?,
    ): GooglePlace? {
        if (properties.apiKey.isBlank()) {
            log.warnMapProviderFailure(MapProvider.GOOGLE, MapProviderFailure.API_KEY_MISSING)
            return null
        }

        val request =
            GooglePlaceTextSearchRequest(
                textQuery = placeName,
                languageCode = LANGUAGE_CODE,
                regionCode = REGION_CODE,
                maxResultCount = 1,
                locationBias = coordinates?.toLocationBias(),
            )

        return try {
            restClient
                .post()
                .uri("/v1/places:searchText")
                .header("X-Goog-Api-Key", properties.apiKey)
                .header("X-Goog-FieldMask", "places.id,places.displayName,places.formattedAddress,places.location")
                .body(request)
                .retrieve()
                .body(GooglePlaceTextSearchResponse::class.java)
                ?.places
                ?.firstOrNull()
                ?.toGooglePlace()
        } catch (exception: RestClientException) {
            log.warnMapProviderFailure(
                provider = MapProvider.GOOGLE,
                failure = MapProviderFailure.REQUEST_FAILED,
                status = (exception as? RestClientResponseException)?.statusCode?.value(),
                cause = exception,
            )
            null
        }
    }

    private fun GooglePlaceResponse.toGooglePlace(): GooglePlace? {
        if (id.isNullOrBlank() && displayName?.text.isNullOrBlank() && formattedAddress.isNullOrBlank() && location == null) {
            return null
        }
        return GooglePlace(
            id = id?.takeIf(String::isNotBlank),
            name = displayName?.text,
            address = formattedAddress,
            latitude = location?.latitude,
            longitude = location?.longitude,
        )
    }

    private fun GoogleMapCoordinates.toLocationBias(): GooglePlaceLocationBias =
        GooglePlaceLocationBias(
            circle =
                GooglePlaceCircle(
                    center =
                        GooglePlaceLocationResponse(
                            latitude = latitude,
                            longitude = longitude,
                        ),
                    radius = LOCATION_BIAS_RADIUS_METERS,
                ),
        )

    companion object {
        private val log = LoggerFactory.getLogger(GooglePlacesClient::class.java)
        private const val LANGUAGE_CODE = "ko"
        private const val REGION_CODE = "KR"
        private const val LOCATION_BIAS_RADIUS_METERS = 100.0
    }
}

data class GooglePlace(
    val id: String?,
    val name: String?,
    val address: String?,
    val latitude: BigDecimal?,
    val longitude: BigDecimal?,
)

private data class GooglePlaceResponse(
    val id: String? = null,
    val displayName: GooglePlaceDisplayNameResponse? = null,
    val formattedAddress: String? = null,
    val location: GooglePlaceLocationResponse? = null,
)

private data class GooglePlaceDisplayNameResponse(
    val text: String,
)

private data class GooglePlaceLocationResponse(
    val latitude: BigDecimal,
    val longitude: BigDecimal,
)

private data class GooglePlaceTextSearchRequest(
    val textQuery: String,
    val languageCode: String,
    val regionCode: String,
    val maxResultCount: Int,
    val locationBias: GooglePlaceLocationBias?,
)

private data class GooglePlaceLocationBias(
    val circle: GooglePlaceCircle,
)

private data class GooglePlaceCircle(
    val center: GooglePlaceLocationResponse,
    val radius: Double,
)

private data class GooglePlaceTextSearchResponse(
    val places: List<GooglePlaceResponse> = emptyList(),
)
