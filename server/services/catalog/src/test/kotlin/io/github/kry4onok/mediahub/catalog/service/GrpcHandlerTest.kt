package io.github.kry4onok.mediahub.catalog.service

import io.github.kry4onok.mediahub.catalog.application.GetMediaItem
import io.github.kry4onok.mediahub.catalog.domain.MediaItem
import io.github.kry4onok.mediahub.catalog.domain.MediaProvider
import io.github.kry4onok.mediahub.catalog.domain.MediaType
import io.github.kry4onok.mediahub.catalog.port.MediaRepository
import io.github.kry4onok.mediahub.contracts.v1.CatalogServiceGrpcKt
import io.github.kry4onok.mediahub.contracts.v1.GetMediaRequest
import io.github.kry4onok.mediahub.runtime.GrpcServiceAuth
import io.github.kry4onok.mediahub.runtime.serviceHeaders
import io.grpc.Status
import io.grpc.StatusException
import io.grpc.inprocess.InProcessChannelBuilder
import io.grpc.inprocess.InProcessServerBuilder
import kotlinx.coroutines.runBlocking
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class GrpcHandlerTest {
    @Test
    fun `actual handler rejects invalid UUID before repository access and maps missing media`() =
        runBlocking {
            val reads = AtomicInteger()
            val repository =
                object : MediaRepository {
                    override suspend fun findById(id: UUID): MediaItem? {
                        reads.incrementAndGet()
                        return null
                    }

                    override suspend fun findByExternalReference(
                        provider: MediaProvider,
                        externalId: String,
                    ): MediaItem? = error("Unexpected call")

                    override suspend fun create(item: MediaItem): MediaItem = error("Unexpected call")

                    override suspend fun search(
                        type: MediaType?,
                        query: String?,
                        limit: Int,
                        offset: Int,
                    ): List<MediaItem> = error("Unexpected call")
                }
            val token = "s".repeat(32)
            val name = InProcessServerBuilder.generateName()
            val server =
                InProcessServerBuilder
                    .forName(name)
                    .directExecutor()
                    .intercept(GrpcServiceAuth(token))
                    .addService(CatalogGrpcService(GetMediaItem(repository)))
                    .build()
                    .start()
            val channel = InProcessChannelBuilder.forName(name).directExecutor().build()
            try {
                val stub =
                    CatalogServiceGrpcKt
                        .CatalogServiceCoroutineStub(channel)
                        .withInterceptors(serviceHeaders(token, "handler-test"))
                        .withDeadlineAfter(5, TimeUnit.SECONDS)
                for (id in listOf("", "not-a-uuid", "1-1-1-1-1")) {
                    val error = assertFailsWith<StatusException> { stub.getMedia(GetMediaRequest.newBuilder().setId(id).build()) }
                    assertEquals(Status.Code.INVALID_ARGUMENT, error.status.code)
                }
                assertEquals(0, reads.get())
                val error =
                    assertFailsWith<StatusException> {
                        stub.getMedia(GetMediaRequest.newBuilder().setId(UUID.randomUUID().toString()).build())
                    }
                assertEquals(Status.Code.NOT_FOUND, error.status.code)
                assertEquals(1, reads.get())
            } finally {
                channel.shutdownNow()
                server.shutdownNow()
            }
        }
}
