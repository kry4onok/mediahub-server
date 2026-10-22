package io.github.kry4onok.mediahub.routes

import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.Route

fun Route.healthRoutes() {
    get("/health") {
        call.respondText("MediaHub server is running")
    }
}
