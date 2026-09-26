package io.github.kry4onok.mediahub.routes

import io.ktor.server.application.Application
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing

fun Application.configureHealthRoutes() {
    routing {
        get("/health") {
            call.respondText("MediaHub server is running")
        }
    }
}

