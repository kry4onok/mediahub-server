package io.github.kry4onok.mediahub.client.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ApiClientTest {
    @Test
    fun searchEncodesQueryAndDoesNotSendSessionTokenToPublicEndpoint() =
        runTest {
            val http =
                HttpClient(
                    MockEngine { request ->
                        assertEquals("Аниме & кино", request.url.parameters["query"])
                        assertEquals("SERIES", request.url.parameters["type"])
                        assertNull(request.headers[HttpHeaders.Authorization])
                        respond("[]", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                    },
                )
            ApiClient(ServerAddress.parse("http://localhost:8080"), http) { "jwt" }.use {
                assertEquals(emptyList(), it.searchMedia("Аниме & кино", "SERIES", 20, 0))
            }
        }

    @Test
    fun protectedFailureHasTypedStatusAndMutationIsNeverRetried() =
        runTest {
            var calls = 0
            val http =
                HttpClient(
                    MockEngine { request ->
                        calls++
                        assertEquals("Bearer jwt", request.headers[HttpHeaders.Authorization])
                        respond(
                            """{"code":"dependency_unavailable","message":"Unavailable"}""",
                            HttpStatusCode.ServiceUnavailable,
                            headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    },
                )
            ApiClient(ServerAddress.parse("http://localhost:8080"), http) { "jwt" }.use {
                val failure = assertFailsWith<ApiFailure> { it.addEntry("media-id") }
                assertEquals(503, failure.status)
                assertEquals("dependency_unavailable", failure.code)
                assertEquals(1, calls)
            }
        }

    @Test
    fun requestCancellationPropagatesWithoutBeingWrappedAsNetworkFailure() =
        runTest {
            val http = HttpClient(MockEngine { throw CancellationException("cancelled") })
            ApiClient(ServerAddress.parse("http://localhost:8080"), http) { null }.use {
                assertFailsWith<CancellationException> { it.searchMedia("", null, 20, 0) }
            }
        }

    @Test
    fun nullableRatingsAndLongVersionsSurviveRealResponseDecoding() =
        runTest {
            val http =
                HttpClient(
                    MockEngine {
                        respond(
                            """[{"id":"entry","mediaId":"media","status":"PLANNED","progress":0,"rating":null,"version":9007199254740993,"createdAt":"2026-12-17T00:00:00Z","updatedAt":"2026-12-17T00:00:00Z"}]""",
                            HttpStatusCode.OK,
                            headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    },
                )
            ApiClient(ServerAddress.parse("http://localhost:8080"), http) { "jwt" }.use {
                val entry = it.library(null, null, 20, 0).single()
                assertEquals(9007199254740993L, entry.version)
                assertNull(entry.rating)
            }
        }

    @Test
    fun validationAuthorizationConflictAndDependencyErrorsRemainDistinct() =
        runTest {
            for (status in listOf(400, 401, 409, 503, 504)) {
                val http =
                    HttpClient(
                        MockEngine {
                            respond(
                                """{"code":"test_error","message":"server detail"}""",
                                HttpStatusCode.fromValue(status),
                                headersOf(HttpHeaders.ContentType, "application/json"),
                            )
                        },
                    )
                ApiClient(ServerAddress.parse("http://localhost:8080"), http) { "jwt" }.use {
                    val error = assertFailsWith<ApiFailure> { it.profile() }
                    assertEquals(status, error.status)
                    assertEquals("test_error", error.code)
                }
            }
        }

    @Test
    fun stalledMutationEndsInTimeoutWithoutRetry() =
        runTest {
            var calls = 0
            val http =
                HttpClient(
                    MockEngine {
                        calls++
                        awaitCancellation()
                    },
                )
            ApiClient(ServerAddress.parse("http://localhost:8080"), http, requestTimeoutMillis = 50) { "jwt" }.use {
                val failure = assertFailsWith<ApiFailure> { it.addEntry("media") }
                assertNull(failure.status)
                assertEquals("network_timeout", failure.code)
                assertEquals(1, calls)
            }
        }

    @Test
    fun cancellationWhileReadingErrorBodyIsNotConvertedToHttpFailure() =
        runTest {
            val http =
                HttpClient(
                    MockEngine {
                        val body = ByteChannel(autoFlush = true)
                        body.cancel(CancellationException("cancelled while reading"))
                        respond(body, HttpStatusCode.ServiceUnavailable, headersOf(HttpHeaders.ContentType, "application/json"))
                    },
                )
            ApiClient(ServerAddress.parse("http://localhost:8080"), http) { "jwt" }.use {
                assertFailsWith<CancellationException> { it.profile() }
            }
        }
}
