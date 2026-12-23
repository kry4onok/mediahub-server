package io.github.kry4onok.mediahub.catalog.api

import io.github.kry4onok.mediahub.catalog.application.CreateMediaItem
import io.github.kry4onok.mediahub.catalog.application.GetMediaItem
import io.github.kry4onok.mediahub.catalog.application.SearchMediaItems
import io.github.kry4onok.mediahub.catalog.application.error.InvalidMediaItemException
import io.github.kry4onok.mediahub.catalog.domain.MediaItem
import io.github.kry4onok.mediahub.catalog.domain.MediaProvider
import io.github.kry4onok.mediahub.catalog.domain.MediaType
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable
import java.util.UUID

fun Route.catalogRoutes(
    createMediaItem: CreateMediaItem,
    getMediaItem: GetMediaItem,
    searchMediaItems: SearchMediaItems,
) {
    route("/api/v1/catalog") {
        get("/health") {
            call.respondText("catalog: ok")
        }

        get("/items") {
            val type = call.request.queryParameters["type"]?.toMediaType()
            val query = call.request.queryParameters["query"]
            val limit = call.request.queryParameters["limit"].toIntParameter("limit", 20)
            val offset = call.request.queryParameters["offset"].toIntParameter("offset", 0)
            val items = searchMediaItems.search(type, query, limit, offset)
            call.respond(items.map(MediaItem::toResponse))
        }

        get("/items/{id}") {
            val item = getMediaItem.get(call.parameters["id"].toUuidParameter("id"))
            call.respond(item.toResponse())
        }

        authenticate("auth-jwt") {
            post("/items") {
                val request = call.receive<CreateMediaItemRequest>()
                val item =
                    createMediaItem.create(
                        provider = request.provider.toMediaProvider(),
                        externalId = request.externalId,
                        type = request.type.toMediaType(),
                        title = request.title,
                        totalUnits = request.totalUnits,
                        externalRating = request.externalRating,
                    )
                call.respond(HttpStatusCode.Created, item.toResponse())
            }
        }
    }
}

private fun String.toMediaProvider(): MediaProvider =
    MediaProvider.entries.find { it.name.equals(this, ignoreCase = true) }
        ?: throw InvalidMediaItemException("Unknown provider: $this")

private fun String.toMediaType(): MediaType =
    MediaType.entries.find { it.name.equals(this, ignoreCase = true) }
        ?: throw InvalidMediaItemException("Unknown media type: $this")

private fun String?.toIntParameter(
    name: String,
    default: Int,
): Int =
    this?.toIntOrNull() ?: if (this == null) {
        default
    } else {
        throw InvalidMediaItemException("$name must be an integer")
    }

private fun String?.toUuidParameter(name: String): UUID =
    this?.let { value -> runCatching { UUID.fromString(value) }.getOrNull() }
        ?: throw InvalidMediaItemException("$name must be a UUID")

internal fun MediaItem.toResponse(): MediaItemResponse =
    MediaItemResponse(
        id = id.toString(),
        provider = provider.name,
        externalId = externalId,
        type = type.name,
        title = title,
        totalUnits = totalUnits,
        externalRating = externalRating,
        createdAt = createdAt.toString(),
        communityRating = communityRating,
        ratingsCount = ratingsCount,
    )

@Serializable
private data class CreateMediaItemRequest(
    val provider: String,
    val externalId: String,
    val type: String,
    val title: String,
    val totalUnits: Int,
    val externalRating: Double? = null,
)

@Serializable
internal data class MediaItemResponse(
    val id: String,
    val provider: String,
    val externalId: String,
    val type: String,
    val title: String,
    val totalUnits: Int,
    val externalRating: Double?,
    val createdAt: String,
    val communityRating: Double?,
    val ratingsCount: Long,
)
