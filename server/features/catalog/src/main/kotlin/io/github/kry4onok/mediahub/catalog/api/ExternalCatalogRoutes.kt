package io.github.kry4onok.mediahub.catalog.api

import io.github.kry4onok.mediahub.catalog.application.ImportExternalMedia
import io.github.kry4onok.mediahub.catalog.application.error.InvalidMediaItemException
import io.github.kry4onok.mediahub.catalog.domain.MediaProvider
import io.github.kry4onok.mediahub.catalog.domain.MediaType
import io.ktor.server.auth.authenticate
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route

fun Route.externalCatalogRoutes(catalog: ImportExternalMedia) {
    authenticate("auth-jwt") {
        route("/api/v1/catalog/external/{provider}") {
            get {
                val provider =
                    MediaProvider.entries.find { it.name.equals(call.parameters["provider"], true) }
                        ?: throw InvalidMediaItemException("Unknown provider")
                val type =
                    MediaType.entries.find { it.name == call.request.queryParameters["type"] }
                        ?: throw InvalidMediaItemException("Choose a media type")
                call.respond(catalog.search(provider, call.request.queryParameters["query"].orEmpty(), type))
            }
            post("/{externalId}/import") {
                val provider =
                    MediaProvider.entries.find { it.name.equals(call.parameters["provider"], true) }
                        ?: throw InvalidMediaItemException("Unknown provider")
                val type =
                    MediaType.entries.find { it.name == call.request.queryParameters["type"] }
                        ?: throw InvalidMediaItemException("Choose a media type")
                val id =
                    call.parameters["externalId"]?.takeIf { it.length in 1..100 }
                        ?: throw InvalidMediaItemException("Invalid external id")
                call.respond(catalog.importMedia(provider, id, type).toResponse())
            }
        }
    }
}
