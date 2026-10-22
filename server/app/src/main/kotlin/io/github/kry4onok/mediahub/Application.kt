package io.github.kry4onok.mediahub

import io.github.kry4onok.mediahub.catalog.api.catalogRoutes
import io.github.kry4onok.mediahub.identity.api.identityRoutes
import io.github.kry4onok.mediahub.library.api.libraryRoutes
import io.github.kry4onok.mediahub.plugins.configureHttp
import io.github.kry4onok.mediahub.plugins.configureMonitoring
import io.github.kry4onok.mediahub.plugins.configureAuthentication
import io.github.kry4onok.mediahub.plugins.configureStatusPages
import io.github.kry4onok.mediahub.routes.healthRoutes
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.plugins.swagger.swaggerUI
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.get
import io.ktor.server.routing.routing

fun Application.module() {
    val dependencies = ApplicationDependencies.create(environment.config)
    monitor.subscribe(ApplicationStopped) {
        dependencies.close()
    }

    configureApplication(dependencies)
}

internal fun Application.configureApplication(dependencies: ApplicationDependencies) {
    configureHttp()
    configureMonitoring()
    configureStatusPages()
    configureAuthentication(
        tokenService = dependencies.jwtAccessTokenService,
        realmName = dependencies.jwtRealm,
    )

    routing {
        apiDocumentationRoutes()
        healthRoutes()
        identityRoutes(
            registerUser = dependencies.registerUser,
            loginUser = dependencies.loginUser,
            getUserProfile = dependencies.getUserProfile,
            updateUserProfile = dependencies.updateUserProfile,
        )
        catalogRoutes(
            createMediaItem = dependencies.createMediaItem,
            getMediaItem = dependencies.getMediaItem,
            searchMediaItems = dependencies.searchMediaItems,
        )
        libraryRoutes(
            addLibraryEntry = dependencies.addLibraryEntry,
            getLibraryEntries = dependencies.getLibraryEntries,
            updateLibraryEntry = dependencies.updateLibraryEntry,
            deleteLibraryEntry = dependencies.deleteLibraryEntry,
        )
    }
}

/** Lightweight configuration used by tests that only verify the server health endpoint. */
internal fun Application.configureHealthApplication() {
    configureHttp()
    configureMonitoring()
    configureStatusPages()

    routing {
        apiDocumentationRoutes()
        healthRoutes()
    }
}

private fun io.ktor.server.routing.Route.apiDocumentationRoutes() {
    get("/") {
        call.respondRedirect("/swagger")
    }
    swaggerUI(path = "swagger", swaggerFile = "openapi/documentation.yaml")
}
