package org.com.belog.prelog.infrastructure.kakao

import org.com.belog.prelog.config.KakaoMapsConfig
import org.com.belog.prelog.config.KakaoMapsProperties
import org.com.belog.prelog.domain.MapProvider
import org.com.belog.prelog.domain.PlanLocation
import org.com.belog.prelog.infrastructure.MapProviderFailure
import org.com.belog.prelog.infrastructure.PlanLocationResolver
import org.com.belog.prelog.infrastructure.warnMapProviderFailure
import org.com.belog.prelog.service.result.PlanLocationResolution
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Component
import org.springframework.web.util.HtmlUtils
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.math.BigDecimal
import java.net.URI
import java.net.URLDecoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.ExecutionException
import java.util.concurrent.Flow
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

@Component
class KakaoMapLocationResolver(
    @Qualifier(KakaoMapsConfig.KAKAO_MAPS_HTTP_CLIENT) private val httpClient: HttpClient,
    private val properties: KakaoMapsProperties,
    private val urlDetector: KakaoMapUrlDetector,
) : PlanLocationResolver {
    override val provider: MapProvider = MapProvider.KAKAO

    override fun resolve(url: String): PlanLocationResolution {
        val uri = runCatching { URI.create(url.trim()) }.getOrNull() ?: return PlanLocationResolution.NotApplicable
        if (!urlDetector.supports(uri)) {
            return PlanLocationResolution.NotApplicable
        }

        val placeId = resolvePlaceId(uri) ?: return PlanLocationResolution.ProviderFailed(MapProvider.KAKAO)
        val failed = PlanLocationResolution.ProviderFailed(MapProvider.KAKAO, placeId)
        val placeUri = URI.create("https://${KakaoMapUrlDetector.PLACE_HOST}/$placeId")
        val html = fetchPlacePage(placeUri) ?: return failed
        val metadata = parseMetadata(html)
        if (!isMatchingPlace(metadata["og:url"], placeId)) {
            log.warnMapProviderFailure(MapProvider.KAKAO, MapProviderFailure.PLACE_METADATA_MISSING)
            return failed
        }

        val placeName = metadata["og:title"]?.let(HtmlUtils::htmlUnescape)?.takeIf(String::isNotBlank)
        val address = metadata["og:description"]?.let(HtmlUtils::htmlUnescape)?.takeIf(String::isNotBlank)
        val partial = failed.copy(placeName = placeName, address = address)
        val coordinates = parseCoordinates(metadata["twitter:image"]?.let(HtmlUtils::htmlUnescape))
        if (coordinates == null) {
            log.warnMapProviderFailure(MapProvider.KAKAO, MapProviderFailure.COORDINATES_MISSING)
            return partial
        }

        return try {
            PlanLocationResolution.Resolved(
                PlanLocation.create(
                    provider = MapProvider.KAKAO,
                    externalPlaceId = placeId,
                    placeName = placeName,
                    address = address,
                    latitude = coordinates.first,
                    longitude = coordinates.second,
                ),
            )
        } catch (exception: IllegalArgumentException) {
            partial
        }
    }

    private fun resolvePlaceId(uri: URI): String? {
        var currentUri = uri
        repeat(MAX_REDIRECTS) {
            if (!urlDetector.isShortUrl(currentUri)) {
                return extractPlaceId(currentUri)
            }
            currentUri = redirectTarget(currentUri) ?: return null
        }

        return extractPlaceId(currentUri)
    }

    private fun extractPlaceId(uri: URI): String? =
        when {
            urlDetector.isPlaceUrl(uri) -> PLACE_PATH_REGEX.matchEntire(uri.path.orEmpty())?.groupValues?.get(1)
            urlDetector.isAppLinkUrl(uri) && uri.path == APP_LINK_PLACE_PATH ->
                uri.rawQuery
                    ?.split("&")
                    ?.firstNotNullOfOrNull { parameter ->
                        parameter.removePrefix("$APP_LINK_PLACE_ID_PARAMETER=").takeIf { it != parameter }
                    }?.takeIf(PLACE_ID_REGEX::matches)
            else -> null
        }

    private fun redirectTarget(uri: URI): URI? {
        val request =
            HttpRequest
                .newBuilder(uri)
                .timeout(properties.readTimeout)
                .GET()
                .build()

        return try {
            val response = sendWithBodyTimeout(request, HttpResponse.BodyHandlers.discarding()) ?: return null
            if (response.statusCode() !in REDIRECT_STATUS_CODES) {
                log.warnMapProviderFailure(MapProvider.KAKAO, MapProviderFailure.UNEXPECTED_STATUS, status = response.statusCode())
                return null
            }
            val nextUri =
                response
                    .headers()
                    .firstValue("Location")
                    .orElse(null)
                    ?.let { location -> runCatching { uri.resolve(location) }.getOrNull() }
            if (nextUri == null) {
                log.warnMapProviderFailure(MapProvider.KAKAO, MapProviderFailure.INVALID_REDIRECT, status = response.statusCode())
            }
            nextUri
        } catch (exception: IllegalArgumentException) {
            log.warnMapProviderFailure(MapProvider.KAKAO, MapProviderFailure.REQUEST_FAILED, cause = exception)
            null
        }
    }

    private fun fetchPlacePage(uri: URI): String? {
        val request =
            HttpRequest
                .newBuilder(uri)
                .timeout(properties.readTimeout)
                .GET()
                .build()
        val response =
            sendWithBodyTimeout(request) { responseInfo ->
                val contentType =
                    responseInfo
                        .headers()
                        .firstValue("Content-Type")
                        .orElse("")
                        .substringBefore(";")
                        .trim()
                HtmlBodySubscriber(acceptBody = responseInfo.statusCode() == 200 && contentType == "text/html")
            }
                ?: return null
        val body = response.body()
        if (body == null) {
            val failure =
                if (response.statusCode() == 200) MapProviderFailure.INVALID_BODY else MapProviderFailure.UNEXPECTED_STATUS
            log.warnMapProviderFailure(MapProvider.KAKAO, failure, status = response.statusCode())
            return null
        }
        return String(body, StandardCharsets.UTF_8)
    }

    private fun <T> sendWithBodyTimeout(
        request: HttpRequest,
        bodyHandler: HttpResponse.BodyHandler<T>,
    ): HttpResponse<T>? {
        val response = httpClient.sendAsync(request, bodyHandler)
        return try {
            response.get(properties.readTimeout.toNanos(), TimeUnit.NANOSECONDS)
        } catch (exception: TimeoutException) {
            response.cancel(true)
            log.warnMapProviderFailure(MapProvider.KAKAO, MapProviderFailure.REQUEST_FAILED, cause = exception)
            null
        } catch (exception: InterruptedException) {
            response.cancel(true)
            Thread.currentThread().interrupt()
            log.warnMapProviderFailure(MapProvider.KAKAO, MapProviderFailure.REQUEST_FAILED, cause = exception)
            null
        } catch (exception: ExecutionException) {
            if (exception.cause !is IOException) {
                throw exception
            }
            log.warnMapProviderFailure(MapProvider.KAKAO, MapProviderFailure.REQUEST_FAILED, cause = exception)
            null
        }
    }

    private fun parseMetadata(html: String): Map<String, String> =
        META_TAG_REGEX
            .findAll(html)
            .mapNotNull { match ->
                val attributes =
                    ATTRIBUTE_REGEX
                        .findAll(match.value)
                        .associate { attribute ->
                            attribute.groupValues[1].lowercase() to
                                (attribute.groupValues[2].ifEmpty { attribute.groupValues[3] })
                        }
                val name = attributes["property"] ?: attributes["name"]
                val content = attributes["content"]
                if (name == null || content == null) null else name.lowercase() to content
            }.toMap()

    private fun isMatchingPlace(
        canonicalUrl: String?,
        expectedPlaceId: String,
    ): Boolean {
        val uri = runCatching { URI.create(canonicalUrl ?: return false) }.getOrNull() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            uri.host.equals(KakaoMapUrlDetector.PLACE_HOST, ignoreCase = true) &&
            PLACE_PATH_REGEX.matchEntire(uri.path.orEmpty())?.groupValues?.get(1) == expectedPlaceId
    }

    private fun parseCoordinates(imageUrl: String?): Pair<BigDecimal, BigDecimal>? {
        val uri = runCatching { URI.create(imageUrl ?: return null) }.getOrNull() ?: return null
        if (uri.host?.lowercase() != STATIC_MAP_HOST || uri.path != STATIC_MAP_PATH) {
            return null
        }

        val parameters =
            uri.rawQuery
                ?.split("&")
                ?.mapNotNull { parameter ->
                    val parts = parameter.split("=", limit = 2)
                    parts.getOrNull(1)?.let { value -> parts[0] to URLDecoder.decode(value, StandardCharsets.UTF_8) }
                }?.toMap()
                ?: return null
        if (parameters["srs"] != "wgs84" || parameters["type"] != "place") {
            return null
        }

        val match = COORDINATES_REGEX.matchEntire(parameters["m"] ?: return null) ?: return null
        return runCatching { BigDecimal(match.groupValues[2]) to BigDecimal(match.groupValues[1]) }.getOrNull()
    }

    private class HtmlBodySubscriber(
        private val acceptBody: Boolean,
    ) : HttpResponse.BodySubscriber<ByteArray?> {
        private val result = CompletableFuture<ByteArray?>()
        private val buffer = ByteArrayOutputStream()
        private lateinit var subscription: Flow.Subscription

        override fun getBody(): CompletionStage<ByteArray?> = result

        override fun onSubscribe(subscription: Flow.Subscription) {
            this.subscription = subscription
            if (acceptBody) {
                subscription.request(1)
            } else {
                subscription.cancel()
                result.complete(null)
            }
        }

        override fun onNext(items: List<ByteBuffer>) {
            if (items.sumOf { it.remaining().toLong() } > MAX_HTML_BYTES - buffer.size()) {
                subscription.cancel()
                result.complete(null)
                return
            }

            for (item in items) {
                val bytes = ByteArray(item.remaining())
                item.get(bytes)
                buffer.writeBytes(bytes)
            }
            subscription.request(1)
        }

        override fun onError(throwable: Throwable) {
            result.completeExceptionally(throwable)
        }

        override fun onComplete() {
            result.complete(buffer.toByteArray())
        }
    }

    companion object {
        private val log = LoggerFactory.getLogger(KakaoMapLocationResolver::class.java)
        private const val STATIC_MAP_HOST = "staticmap.kakao.com"
        private const val STATIC_MAP_PATH = "/staticmap/og"
        private const val MAX_HTML_BYTES = 65_536
        private const val MAX_REDIRECTS = 3
        private const val APP_LINK_PLACE_PATH = "/place"
        private const val APP_LINK_PLACE_ID_PARAMETER = "id"
        private val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)
        private val PLACE_ID_REGEX = Regex("[1-9]\\d{0,19}")
        private val PLACE_PATH_REGEX = Regex("^/([1-9]\\d{0,19})/?$")
        private val META_TAG_REGEX = Regex("<meta\\b[^>]*>", RegexOption.IGNORE_CASE)
        private val ATTRIBUTE_REGEX = Regex("([\\w:-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')")
        private val COORDINATES_REGEX = Regex("^(-?\\d+(?:\\.\\d+)?),(-?\\d+(?:\\.\\d+)?)$")
    }
}
