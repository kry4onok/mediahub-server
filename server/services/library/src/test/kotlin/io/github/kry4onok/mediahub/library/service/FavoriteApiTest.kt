package io.github.kry4onok.mediahub.library.service

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import io.github.kry4onok.mediahub.library.api.favoriteRoutes
import io.github.kry4onok.mediahub.library.application.ManageFavorites
import io.github.kry4onok.mediahub.library.domain.Favorite
import io.github.kry4onok.mediahub.library.port.FavoriteRepository
import io.github.kry4onok.mediahub.library.port.MediaDetails
import io.github.kry4onok.mediahub.library.port.MediaLookup
import io.github.kry4onok.mediahub.library.port.UserLookup
import io.github.kry4onok.mediahub.runtime.RuntimeConfig
import io.github.kry4onok.mediahub.runtime.configureApi
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

class FavoriteApiTest {
    private val config =
        RuntimeConfig.load(
            "library",
            mapOf("DATABASE_PASSWORD" to "test", "JWT_SECRET" to "x".repeat(32), "SERVICE_TOKEN" to "y".repeat(32)),
        )
    private val owner = UUID.randomUUID()
    private val other = UUID.randomUUID()
    private val media = UUID.randomUUID()
    private val root = "/api/v1/library/favorites"

    private fun token(user: UUID) =
        JWT
            .create()
            .withSubject(user.toString())
            .withIssuer(config.jwtIssuer)
            .withAudience(config.jwtAudience)
            .withExpiresAt(Instant.now().plusSeconds(120))
            .sign(Algorithm.HMAC256(config.jwtSecret))

    @Test fun `authenticated favorite contract isolates owners and deletes idempotently`() =
        testApplication {
            val records = mutableMapOf<Pair<UUID, UUID>, Favorite>()
            val repository =
                object : FavoriteRepository {
                    override suspend fun find(
                        userId: UUID,
                        mediaId: UUID,
                    ) = records[userId to mediaId]

                    override suspend fun put(favorite: Favorite) = records.getOrPut(favorite.userId to favorite.mediaId) { favorite }

                    override suspend fun remove(
                        userId: UUID,
                        mediaId: UUID,
                    ) {
                        records.remove(userId to mediaId)
                    }

                    override suspend fun list(
                        userId: UUID,
                        limit: Int,
                        offset: Int,
                    ) = records.values
                        .filter { it.userId == userId }
                        .drop(offset)
                        .take(limit)
                }
            application {
                configureApi(config, ::libraryError)
                routing { favoriteRoutes(ManageFavorites(repository, MediaLookup { MediaDetails(it, 1) }, UserLookup { true })) }
            }
            assertEquals(HttpStatusCode.Unauthorized, client.put("$root/$media").status)
            repeat(2) { assertEquals(HttpStatusCode.OK, client.put("$root/$media") { bearerAuth(token(owner)) }.status) }
            assertEquals(1, records.size)
            val foreign = client.get("$root/$media") { bearerAuth(token(other)) }
            assertEquals(
                "false",
                Json
                    .parseToJsonElement(foreign.bodyAsText())
                    .jsonObject
                    .getValue("favorite")
                    .jsonPrimitive.content,
            )
            assertEquals(HttpStatusCode.NoContent, client.delete("$root/$media") { bearerAuth(token(other)) }.status)
            assertEquals(1, records.size)
            assertEquals("[]", client.get(root) { bearerAuth(token(other)) }.bodyAsText())
            for (path in listOf("$root/not-a-uuid", "$root?limit=0", "$root?offset=-1", "$root?limit=no")) {
                assertEquals(HttpStatusCode.BadRequest, client.get(path) { bearerAuth(token(owner)) }.status)
            }
            repeat(2) { assertEquals(HttpStatusCode.NoContent, client.delete("$root/$media") { bearerAuth(token(owner)) }.status) }
            assertEquals(0, records.size)
        }
}
