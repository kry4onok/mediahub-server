package io.github.kry4onok.mediahub.library.api

import io.github.kry4onok.mediahub.library.application.ManageFavorites
import io.github.kry4onok.mediahub.library.application.error.InvalidLibraryEntryException
import io.github.kry4onok.mediahub.library.domain.Favorite
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable
import java.util.UUID

fun Route.favoriteRoutes(favorites: ManageFavorites) {
    authenticate("auth-jwt") {
        route("/api/v1/library/favorites") {
            get {
                val limit = call.favoritePage("limit", 20)
                val offset = call.favoritePage("offset", 0)
                call.respond(favorites.list(call.favoriteOwner(), limit, offset).map { it.response() })
            }
            get("/{mediaId}") {
                val id = call.favoriteMediaId()
                call.respond(favorites.find(call.favoriteOwner(), id).response(id))
            }
            put("/{mediaId}") {
                val id = call.favoriteMediaId()
                call.respond(favorites.set(call.favoriteOwner(), id, true).response(id))
            }
            delete("/{mediaId}") {
                favorites.set(call.favoriteOwner(), call.favoriteMediaId(), false)
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }
}

private fun ApplicationCall.favoriteOwner(): UUID = UUID.fromString(principal<JWTPrincipal>()!!.payload.subject)

private fun ApplicationCall.favoriteMediaId(): UUID =
    parameters["mediaId"]?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        ?: throw InvalidLibraryEntryException("mediaId must be a UUID")

private fun ApplicationCall.favoritePage(
    name: String,
    default: Int,
): Int {
    val value = request.queryParameters[name] ?: return default
    return value.toIntOrNull() ?: throw InvalidLibraryEntryException("$name must be an integer")
}

private fun Favorite?.response(mediaId: UUID = requireNotNull(this).mediaId) =
    FavoriteResponse(mediaId.toString(), this != null, this?.createdAt?.toString())

@Serializable
private data class FavoriteResponse(
    val mediaId: String,
    val favorite: Boolean,
    val createdAt: String?,
)
