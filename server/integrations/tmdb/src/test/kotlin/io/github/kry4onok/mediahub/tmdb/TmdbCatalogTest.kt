package io.github.kry4onok.mediahub.tmdb

import io.github.kry4onok.mediahub.catalog.domain.MediaType
import io.github.kry4onok.mediahub.catalog.port.ExternalCatalogFailure
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TmdbCatalogTest {
    @Test fun `malformed search envelopes are typed provider failures`() =
        runBlocking {
            for (body in listOf(
                """{}""",
                """{"results":null}""",
                """{"results":{}}""",
                """{"results":[null]}""",
            )) {
                val http = HttpClient(MockEngine { respond(body) })
                try {
                    val failure = assertFailsWith<ExternalCatalogFailure> { TmdbCatalog(http, "token").search("Title", MediaType.MOVIE) }
                    assertEquals("provider_unavailable", failure.code)
                } finally {
                    http.close()
                }
            }
        }

    @Test fun `invalid optional ratings never escape valid range`() =
        runBlocking {
            for (score in listOf("-1", "101", "\"broken\"", "null")) {
                val body = """{"id":1,"title":"Title","vote_average":$score}"""
                val http = HttpClient(MockEngine { respond(body) })
                try {
                    assertEquals(null, TmdbCatalog(http, "token").fetch("1", MediaType.MOVIE).externalRating)
                } finally {
                    http.close()
                }
            }
        }

    @Test fun `different upstream id is rejected`() =
        runBlocking {
            val http = HttpClient(MockEngine { respond("""{"id":2,"title":"Other"}""") })
            assertFailsWith<ExternalCatalogFailure> { TmdbCatalog(http, "token").fetch("movie:1", MediaType.MOVIE) }
            http.close()
        }

    @Test fun `malformed upstream identity is a typed provider failure`() =
        runBlocking {
            val http = HttpClient(MockEngine { respond("""{"title":"Title"}""") })
            assertFailsWith<ExternalCatalogFailure> { TmdbCatalog(http, "token").fetch("1", MediaType.MOVIE) }
            http.close()
        }

    @Test fun `movie has one unit and tv details use real episode count`() =
        runBlocking {
            val http =
                HttpClient(
                    MockEngine { request ->
                        assertEquals("Bearer token", request.headers["Authorization"])
                        if (request.url.encodedPath.contains("movie")) {
                            respond("""{"id":550,"title":"Fight Club","vote_average":8.4}""")
                        } else {
                            respond("""{"id":1399,"name":"Game of Thrones","number_of_episodes":73,"vote_average":8.5}""")
                        }
                    },
                )
            val catalog = TmdbCatalog(http, "token")
            assertEquals(1, catalog.fetch("movie:550", MediaType.MOVIE).totalUnits)
            assertEquals(73, catalog.fetch("tv:1399", MediaType.SERIES).totalUnits)
            http.close()
        }

    @Test fun `missing credential fails explicitly without making request`() =
        runBlocking {
            val http = HttpClient(MockEngine { error("No request without credentials") })
            val failure = assertFailsWith<ExternalCatalogFailure> { TmdbCatalog(http, null).search("Film", MediaType.MOVIE) }
            assertEquals("provider_not_configured", failure.code)
            http.close()
        }
}
