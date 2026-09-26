package io.github.kry4onok.mediahub.identity.api

import io.ktor.server.application.Application
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing

fun Application.configureIdentityModule() {
    routing {
        route("/api/v1/identity") {
            get("/health") {
                call.respondText("identity: ok")
            }
        }
    }
}

