package io.github.kry4onok.mediahub.catalog.api

import io.ktor.server.application.Application
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing

fun Application.configureCatalogModule() {
    routing {
        route("/api/v1/catalog") {
            get("/health") {
                call.respondText("catalog: ok")
            }
        }
    }
}

