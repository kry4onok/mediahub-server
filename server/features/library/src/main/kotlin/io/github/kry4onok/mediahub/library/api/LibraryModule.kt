package io.github.kry4onok.mediahub.library.api

import io.ktor.server.application.Application
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing

fun Application.configureLibraryModule() {
    routing {
        route("/api/v1/library") {
            get("/health") {
                call.respondText("library: ok")
            }
        }
    }
}

