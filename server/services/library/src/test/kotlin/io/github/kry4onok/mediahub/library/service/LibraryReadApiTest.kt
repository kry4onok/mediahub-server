package io.github.kry4onok.mediahub.library.service

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import io.github.kry4onok.mediahub.library.api.libraryRoutes
import io.github.kry4onok.mediahub.library.application.AddLibraryEntry
import io.github.kry4onok.mediahub.library.application.DeleteLibraryEntry
import io.github.kry4onok.mediahub.library.application.GetLibraryEntries
import io.github.kry4onok.mediahub.library.application.UpdateLibraryEntry
import io.github.kry4onok.mediahub.library.domain.LibraryEntry
import io.github.kry4onok.mediahub.library.domain.LibraryStatus
import io.github.kry4onok.mediahub.library.port.LibraryRepository
import io.github.kry4onok.mediahub.library.port.MediaLookup
import io.github.kry4onok.mediahub.library.port.UserLookup
import io.github.kry4onok.mediahub.runtime.RuntimeConfig
import io.github.kry4onok.mediahub.runtime.configureApi
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

class LibraryReadApiTest {
    private val config =
        RuntimeConfig.load(
            "library",
            mapOf(
                "DATABASE_PASSWORD" to "test",
                "JWT_SECRET" to "x".repeat(32),
                "SERVICE_TOKEN" to "y".repeat(32),
            ),
        )
    private val owner = UUID.randomUUID()
    private val entry =
        LibraryEntry(UUID.randomUUID(), owner, UUID.randomUUID(), LibraryStatus.PLANNED, 0, null, 3, Instant.now(), Instant.now())
    private val paths get() = listOf("/api/v1/library/items/${entry.id}", "/api/v1/library/items/by-media/${entry.mediaId}")
    private val repository =
        object : LibraryRepository {
            override suspend fun findByIdForUser(
                id: UUID,
                userId: UUID,
            ) = entry.takeIf { it.id == id && it.userId == userId }

            override suspend fun findByUserAndMedia(
                userId: UUID,
                mediaId: UUID,
            ) = entry.takeIf { it.mediaId == mediaId && it.userId == userId }

            override suspend fun findAllForUser(
                userId: UUID,
                status: LibraryStatus?,
                minimumRating: Int?,
                limit: Int,
                offset: Int,
            ) = error("Exact reads must not scan pages")

            override suspend fun create(entry: LibraryEntry): LibraryEntry = error("read only")

            override suspend fun update(entry: LibraryEntry): LibraryEntry = error("read only")

            override suspend fun delete(
                id: UUID,
                userId: UUID,
            ): Boolean = error("read only")
        }

    private fun ApplicationTestBuilder.api() {
        application {
            configureApi(config, ::libraryError)
            routing {
                libraryRoutes(
                    AddLibraryEntry(
                        repository,
                        MediaLookup {
                            null
                        },
                        UserLookup {
                            true
                        },
                    ),
                    GetLibraryEntries(repository),
                    UpdateLibraryEntry(repository, MediaLookup { null }),
                    DeleteLibraryEntry(repository),
                )
            }
        }
    }

    private fun token(user: UUID) =
        JWT
            .create()
            .withSubject(
                user.toString(),
            ).withIssuer(
                config.jwtIssuer,
            ).withAudience(config.jwtAudience)
            .withExpiresAt(Instant.now().plusSeconds(120))
            .sign(Algorithm.HMAC256(config.jwtSecret))

    @Test fun `owner reads exact entry by id and media without list scan`() =
        testApplication {
            api()
            for (path in paths) {
                val response = client.get(path) { bearerAuth(token(owner)) }
                assertEquals(HttpStatusCode.OK, response.status)
                val json = Json.parseToJsonElement(response.bodyAsText()).jsonObject
                assertEquals(entry.id.toString(), json.getValue("id").jsonPrimitive.content)
                assertEquals("3", json.getValue("version").jsonPrimitive.content)
            }
        }

    @Test fun `foreign and missing entries return domain not found without leaking ownership`() =
        testApplication {
            api()
            for (
            path in paths +
                listOf(
                    "/api/v1/library/items/${UUID.randomUUID()}",
                    "/api/v1/library/items/by-media/${UUID.randomUUID()}",
                )
            ) {
                val response = client.get(path) { bearerAuth(token(UUID.randomUUID())) }
                assertEquals(HttpStatusCode.NotFound, response.status)
                assertEquals(
                    "library_entry_not_found",
                    Json
                        .parseToJsonElement(response.bodyAsText())
                        .jsonObject
                        .getValue("code")
                        .jsonPrimitive.content,
                )
            }
        }

    @Test fun `exact reads require authentication`() =
        testApplication {
            api()
            for (path in paths) assertEquals(HttpStatusCode.Unauthorized, client.get(path).status)
        }
}
