package io.github.kry4onok.mediahub.anilist

import io.github.kry4onok.mediahub.catalog.domain.MediaType
import io.github.kry4onok.mediahub.catalog.port.ExternalCatalogFailure
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class AniListCatalogTest {
    @Test fun `malformed search envelopes are typed provider failures`() =
        runBlocking {
            for (body in listOf(
                """{"data":{}}""",
                """{"data":{"Page":null}}""",
                """{"data":{"Page":{"media":{}}}}""",
                """{"data":{"Page":{"media":[null]}}}""",
            )) {
                val http = HttpClient(MockEngine { respond(body) })
                try {
                    val failure = assertFailsWith<ExternalCatalogFailure> { AniListCatalog(http).search("Title", MediaType.ANIME) }
                    assertEquals("provider_unavailable", failure.code)
                } finally {
                    http.close()
                }
            }
        }

    @Test fun `search caps upstream pages locally`() =
        runBlocking {
            val media = (1..25).joinToString(",") { """{"id":$it,"title":{"romaji":"Title $it"},"episodes":12}""" }
            val http = HttpClient(MockEngine { respond("""{"data":{"Page":{"media":[$media]}}}""") })
            try {
                assertEquals(20, AniListCatalog(http).search("Title", MediaType.ANIME).size)
            } finally {
                http.close()
            }
        }

    @Test fun `invalid optional ratings never escape valid range`() =
        runBlocking {
            for (score in listOf("-1", "101", "\"broken\"", "null")) {
                val body = """{"data":{"Media":{"id":1,"title":{"romaji":"Title"},"episodes":12,"averageScore":$score}}}"""
                val http = HttpClient(MockEngine { respond(body) })
                try {
                    assertEquals(null, AniListCatalog(http).fetch("1", MediaType.ANIME).externalRating)
                } finally {
                    http.close()
                }
            }
        }

    @Test fun `different upstream id is rejected`() =
        runBlocking {
            val http = HttpClient(MockEngine { respond("""{"data":{"Media":{"id":2,"title":{"romaji":"Other"},"episodes":12}}}""") })
            assertFailsWith<ExternalCatalogFailure> { AniListCatalog(http).fetch("1", MediaType.ANIME) }
            http.close()
        }

    @Test fun `malformed upstream identity is a typed provider failure`() =
        runBlocking {
            val http = HttpClient(MockEngine { respond("""{"data":{"Media":{"title":{"romaji":"Title"},"episodes":12}}}""") })
            assertFailsWith<ExternalCatalogFailure> { AniListCatalog(http).fetch("1", MediaType.ANIME) }
            http.close()
        }

    @Test fun `normalizes rating and preserves unknown episode count`() =
        runBlocking {
            val http =
                HttpClient(
                    MockEngine {
                        respond(
                            """{"data":{"Media":{"id":1,"title":{"romaji":"Cowboy Bebop"},"episodes":null,"averageScore":86}}}""",
                        )
                    },
                )
            val item = AniListCatalog(http).fetch("1", MediaType.ANIME)
            assertEquals("Cowboy Bebop", item.title)
            assertEquals(8.6, item.externalRating)
            assertNull(item.totalUnits)
            http.close()
        }

    @Test fun `graphql errors and http outage never become empty successful result`() =
        runBlocking {
            for (status in listOf(HttpStatusCode.OK, HttpStatusCode.ServiceUnavailable)) {
                val http = HttpClient(MockEngine { respond("""{"errors":[{"message":"failed"}]}""", status) })
                assertFailsWith<ExternalCatalogFailure> { AniListCatalog(http).search("Cowboy", MediaType.ANIME) }
                http.close()
            }
        }
}
