package io.github.kry4onok.mediahub

import io.github.kry4onok.mediahub.catalog.api.configureCatalogModule
import io.github.kry4onok.mediahub.identity.api.configureIdentityModule
import io.github.kry4onok.mediahub.library.api.configureLibraryModule
import io.github.kry4onok.mediahub.plugins.configureHttp
import io.github.kry4onok.mediahub.plugins.configureMonitoring
import io.github.kry4onok.mediahub.plugins.configureStatusPages
import io.github.kry4onok.mediahub.routes.configureHealthRoutes
import io.ktor.server.application.Application

fun Application.module() {
    configureHttp()
    configureMonitoring()
    configureStatusPages()
    configureHealthRoutes()

    configureIdentityModule()
    configureCatalogModule()
    configureLibraryModule()
}

