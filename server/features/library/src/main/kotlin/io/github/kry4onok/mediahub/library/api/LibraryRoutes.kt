package io.github.kry4onok.mediahub.library.api

import io.github.kry4onok.mediahub.library.application.AddLibraryEntry
import io.github.kry4onok.mediahub.library.application.DeleteLibraryEntry
import io.github.kry4onok.mediahub.library.application.GetLibraryEntries
import io.github.kry4onok.mediahub.library.application.UpdateLibraryEntry
import io.github.kry4onok.mediahub.library.application.error.InvalidLibraryEntryException
import io.github.kry4onok.mediahub.library.domain.LibraryEntry
import io.github.kry4onok.mediahub.library.domain.LibraryStatus
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable
import java.util.UUID

fun Route.libraryRoutes(
    addLibraryEntry: AddLibraryEntry,
    getLibraryEntries: GetLibraryEntries,
    updateLibraryEntry: UpdateLibraryEntry,
    deleteLibraryEntry: DeleteLibraryEntry,
) {
    route("/api/v1/library") {
        get("/health") {
            call.respondText("library: ok")
        }

        authenticate("auth-jwt") {
            route("/items") {
                get {
                    val status = call.request.queryParameters["status"]?.toLibraryStatus()
                    val minimumRating =
                        call.request.queryParameters["minimumRating"]
                            .toIntParameter("minimumRating", null)
                    val limit =
                        call.request.queryParameters["limit"]
                            .toIntParameter("limit", 20)!!
                    val offset =
                        call.request.queryParameters["offset"]
                            .toIntParameter("offset", 0)!!
                    val items =
                        getLibraryEntries.get(
                            userId = call.authenticatedUserId(),
                            status = status,
                            minimumRating = minimumRating,
                            limit = limit,
                            offset = offset,
                        )
                    call.respond(items.map(LibraryEntry::toResponse))
                }

                get("/{id}") {
                    val entry = getLibraryEntries.getById(call.authenticatedUserId(), call.parameters["id"].toUuid("id"))
                    call.respond(entry.toResponse())
                }

                get("/by-media/{mediaId}") {
                    val entry = getLibraryEntries.getByMedia(call.authenticatedUserId(), call.parameters["mediaId"].toUuid("mediaId"))
                    call.respond(entry.toResponse())
                }

                post {
                    val request = call.receive<AddLibraryEntryRequest>()
                    val entry =
                        addLibraryEntry.add(
                            userId = call.authenticatedUserId(),
                            mediaId = request.mediaId.toUuid("mediaId"),
                        )
                    call.respond(HttpStatusCode.Created, entry.toResponse())
                }

                patch("/{id}") {
                    val request = call.receive<UpdateLibraryEntryRequest>()
                    val entry =
                        updateLibraryEntry.update(
                            userId = call.authenticatedUserId(),
                            entryId = call.parameters["id"].toUuid("id"),
                            status = request.status?.toLibraryStatus(),
                            progress = request.progress,
                            rating = request.rating,
                            clearRating = request.clearRating,
                            expectedVersion = request.version,
                        )
                    call.respond(entry.toResponse())
                }

                delete("/{id}") {
                    deleteLibraryEntry.delete(
                        userId = call.authenticatedUserId(),
                        entryId = call.parameters["id"].toUuid("id"),
                    )
                    call.respond(HttpStatusCode.NoContent)
                }
            }
        }
    }
}

private fun ApplicationCall.authenticatedUserId(): UUID {
    val subject =
        principal<JWTPrincipal>()?.payload?.subject
            ?: error("JWT principal has no subject")
    return UUID.fromString(subject)
}

private fun String.toLibraryStatus(): LibraryStatus =
    LibraryStatus.entries.find { it.name.equals(this, ignoreCase = true) }
        ?: throw InvalidLibraryEntryException("Unknown library status: $this")

private fun String?.toIntParameter(
    name: String,
    default: Int?,
): Int? =
    this?.toIntOrNull() ?: if (this == null) {
        default
    } else {
        throw InvalidLibraryEntryException("$name must be an integer")
    }

private fun String?.toUuid(name: String): UUID =
    this?.let { value -> runCatching { UUID.fromString(value) }.getOrNull() }
        ?: throw InvalidLibraryEntryException("$name must be a UUID")

private fun LibraryEntry.toResponse(): LibraryEntryResponse =
    LibraryEntryResponse(
        id = id.toString(),
        mediaId = mediaId.toString(),
        status = status.name,
        progress = progress,
        rating = rating,
        version = version,
        createdAt = createdAt.toString(),
        updatedAt = updatedAt.toString(),
    )

@Serializable
private data class AddLibraryEntryRequest(
    val mediaId: String,
)

@Serializable
private data class UpdateLibraryEntryRequest(
    val version: Long,
    val status: String? = null,
    val progress: Int? = null,
    val rating: Int? = null,
    val clearRating: Boolean = false,
)

@Serializable
private data class LibraryEntryResponse(
    val id: String,
    val mediaId: String,
    val status: String,
    val progress: Int,
    val rating: Int?,
    val version: Long,
    val createdAt: String,
    val updatedAt: String,
)
