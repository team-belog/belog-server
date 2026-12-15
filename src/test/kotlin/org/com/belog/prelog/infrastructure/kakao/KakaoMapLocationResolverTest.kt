package org.com.belog.prelog.infrastructure.kakao

import org.com.belog.prelog.config.KakaoMapsProperties
import org.com.belog.prelog.domain.MapProvider
import org.com.belog.prelog.service.result.PlanLocationResolution
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertTimeout
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mockito.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class KakaoMapLocationResolverTest {
    @Test
    fun `헤더를 받은 뒤 본문이 멈추면 수신을 취소하고 위치 추출에 실패한다`() {
        withKakaoResponse(
            respond = { socket ->
                socket.writeHeaders(contentLength = 1)
                assertEquals(-1, socket.getInputStream().read(), "클라이언트가 본문 수신을 취소해야 합니다.")
            },
        ) { resolver, headersReceived ->
            val result = assertTimeout(Duration.ofSeconds(3)) { resolver.resolve(PLACE_URL) }

            assertTrue(headersReceived.get())
            assertEquals(PlanLocationResolution.ProviderFailed(MapProvider.KAKAO, "123"), result)
        }
    }

    @ParameterizedTest
    @ValueSource(ints = [65_536, 65_537])
    fun `HTML 본문 크기 제한을 유지한다`(bodySize: Int) {
        val metadata =
            """
            <meta property="og:url" content="$PLACE_URL">
            <meta name="twitter:image" content="https://staticmap.kakao.com/staticmap/og?srs=wgs84&type=place&m=126.98,37.55">
            """.trimIndent()
        val body = (metadata + " ".repeat(bodySize - metadata.length)).toByteArray(StandardCharsets.US_ASCII)

        withKakaoResponse(
            respond = { socket ->
                socket.writeHeaders(body.size)
                socket.getOutputStream().write(body)
                socket.getOutputStream().flush()
            },
        ) { resolver, _ ->
            val result = resolver.resolve(PLACE_URL)

            if (bodySize == 65_536) {
                assertIs<PlanLocationResolution.Resolved>(result)
            } else {
                assertEquals(PlanLocationResolution.ProviderFailed(MapProvider.KAKAO, "123"), result)
            }
        }
    }

    private fun withKakaoResponse(
        respond: (Socket) -> Unit,
        verify: (KakaoMapLocationResolver, AtomicBoolean) -> Unit,
    ) {
        val loopback = InetAddress.getLoopbackAddress()
        ServerSocket(0, 1, loopback).use { server ->
            server.soTimeout = SERVER_TIMEOUT_MILLIS
            Executors.newSingleThreadExecutor().use { executor ->
                val exchange =
                    executor.submit {
                        server.accept().use { socket ->
                            socket.soTimeout = SERVER_TIMEOUT_MILLIS
                            val request = socket.getInputStream().bufferedReader(StandardCharsets.US_ASCII)
                            assertTrue(request.readLine().startsWith("GET /123 "))
                            while (!request.readLine().isNullOrEmpty()) {
                                // 요청 헤더의 끝까지 읽는다.
                            }
                            respond(socket)
                        }
                    }

                HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build().use { localClient ->
                    val headersReceived = AtomicBoolean()
                    val endpoint = URI("http", null, loopback.hostAddress, server.localPort, "/123", null, null)
                    val kakaoClient = mock(HttpClient::class.java)
                    `when`(kakaoClient.sendAsync<ByteArray?>(any(), any())).thenAnswer { invocation ->
                        val request = invocation.getArgument<HttpRequest>(0)
                        val handler = invocation.getArgument<HttpResponse.BodyHandler<ByteArray?>>(1)
                        val localRequest =
                            HttpRequest
                                .newBuilder(endpoint)
                                .timeout(request.timeout().orElseThrow())
                                .GET()
                                .build()

                        localClient.sendAsync(localRequest) { responseInfo ->
                            headersReceived.set(true)
                            handler.apply(responseInfo)
                        }
                    }
                    val resolver =
                        KakaoMapLocationResolver(
                            httpClient = kakaoClient,
                            properties = KakaoMapsProperties(Duration.ofSeconds(1), Duration.ofSeconds(1)),
                            urlDetector = KakaoMapUrlDetector(),
                        )

                    verify(resolver, headersReceived)
                    exchange.get(SERVER_TIMEOUT_MILLIS.toLong(), TimeUnit.MILLISECONDS)
                }
            }
        }
    }

    private fun Socket.writeHeaders(contentLength: Int) {
        val headers = "HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: $contentLength\r\n\r\n"
        getOutputStream().write(headers.toByteArray(StandardCharsets.US_ASCII))
        getOutputStream().flush()
    }

    companion object {
        private const val PLACE_URL = "https://place.map.kakao.com/123"
        private const val SERVER_TIMEOUT_MILLIS = 5_000
    }
}
