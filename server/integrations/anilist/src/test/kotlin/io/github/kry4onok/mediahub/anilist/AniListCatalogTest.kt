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
