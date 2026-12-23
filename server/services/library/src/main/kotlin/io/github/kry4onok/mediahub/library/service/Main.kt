package io.github.kry4onok.mediahub.library.service

import io.github.kry4onok.mediahub.library.api.favoriteRoutes
import io.github.kry4onok.mediahub.library.api.libraryRoutes
import io.github.kry4onok.mediahub.library.application.AddLibraryEntry
import io.github.kry4onok.mediahub.library.application.DeleteLibraryEntry
import io.github.kry4onok.mediahub.library.application.GetLibraryEntries
import io.github.kry4onok.mediahub.library.application.ManageFavorites
import io.github.kry4onok.mediahub.library.application.UpdateLibraryEntry
import io.github.kry4onok.mediahub.library.infrastructure.persistence.JdbcFavoriteRepository
import io.github.kry4onok.mediahub.library.infrastructure.persistence.JpaLibraryRepository
import io.github.kry4onok.mediahub.runtime.grpcChannel
import io.github.kry4onok.mediahub.runtime.runService
import io.ktor.server.routing.routing

fun main() =
    runService("library", ::libraryError) { context ->
        val repository = JpaLibraryRepository(context.database.entityManagerFactory, context.database.dispatcher)
        val media = GrpcMediaLookup(grpcChannel(context, context.config.catalogTarget), context.config)
        val users = GrpcUserLookup(grpcChannel(context, context.config.identityTarget), context.config)
        startOutboxRelay(context)
        routing {
            favoriteRoutes(ManageFavorites(JdbcFavoriteRepository(context.database.dataSource, context.database.dispatcher), media, users))
            libraryRoutes(
                AddLibraryEntry(repository, media, users),
                GetLibraryEntries(repository),
                UpdateLibraryEntry(repository, media),
                DeleteLibraryEntry(repository),
            )
        }
    }
