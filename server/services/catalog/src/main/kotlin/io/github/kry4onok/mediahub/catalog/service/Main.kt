package io.github.kry4onok.mediahub.catalog.service

import io.github.kry4onok.mediahub.catalog.api.catalogRoutes
import io.github.kry4onok.mediahub.catalog.application.CreateMediaItem
import io.github.kry4onok.mediahub.catalog.application.GetMediaItem
import io.github.kry4onok.mediahub.catalog.application.SearchMediaItems
import io.github.kry4onok.mediahub.catalog.application.error.MediaNotFoundException
import io.github.kry4onok.mediahub.catalog.infrastructure.persistence.JpaMediaRepository
import io.github.kry4onok.mediahub.catalog.infrastructure.persistence.JpaRatingProjection
import io.github.kry4onok.mediahub.contracts.v1.CatalogServiceGrpcKt
import io.github.kry4onok.mediahub.contracts.v1.GetMediaRequest
import io.github.kry4onok.mediahub.contracts.v1.MediaSummary
import io.github.kry4onok.mediahub.runtime.grpcBoundary
import io.github.kry4onok.mediahub.runtime.rpcUuid
import io.github.kry4onok.mediahub.runtime.runService
import io.github.kry4onok.mediahub.runtime.startGrpc
import io.grpc.Status
import io.ktor.server.routing.routing
import kotlinx.coroutines.launch

fun main() =
    runService("catalog", ::catalogError) { context ->
        val repository = JpaMediaRepository(context.database.entityManagerFactory, context.database.dispatcher)
        val getMedia = GetMediaItem(repository)
        startGrpc(context, CatalogGrpcService(getMedia))
        context.scope.launch {
            RatingConsumer(context.config, JpaRatingProjection(context.database.entityManagerFactory, context.database.dispatcher)).run()
        }
        routing { catalogRoutes(CreateMediaItem(repository), getMedia, SearchMediaItems(repository)) }
    }

class CatalogGrpcService(
    private val media: GetMediaItem,
) : CatalogServiceGrpcKt.CatalogServiceCoroutineImplBase() {
    override suspend fun getMedia(request: GetMediaRequest): MediaSummary =
        grpcBoundary {
            val item =
                try {
                    media.get(rpcUuid(request.id))
                } catch (_: MediaNotFoundException) {
                    throw Status.NOT_FOUND.withDescription("Media not found").asException()
                }
            MediaSummary
                .newBuilder()
                .setId(item.id.toString())
                .setTotalUnits(item.totalUnits)
                .build()
        }
}
