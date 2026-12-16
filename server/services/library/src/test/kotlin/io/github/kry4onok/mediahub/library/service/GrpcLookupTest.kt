package io.github.kry4onok.mediahub.library.service

import io.github.kry4onok.mediahub.contracts.v1.CatalogServiceGrpcKt
import io.github.kry4onok.mediahub.contracts.v1.GetMediaRequest
import io.github.kry4onok.mediahub.contracts.v1.MediaSummary
import io.github.kry4onok.mediahub.library.application.error.LibraryDependencyTimeoutException
import io.github.kry4onok.mediahub.library.application.error.LibraryDependencyUnavailableException
import io.github.kry4onok.mediahub.runtime.GrpcServiceAuth
import io.github.kry4onok.mediahub.runtime.RuntimeConfig
import io.grpc.Status
import io.grpc.inprocess.InProcessChannelBuilder
import io.grpc.inprocess.InProcessServerBuilder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class GrpcLookupTest {
    private val id = UUID.fromString("f319b1c2-a888-41f0-8d0e-0bc340c65d80")
    private val token = "service-token".repeat(4)

    private fun config(
        secret: String = token,
        deadline: Long = 2_000,
    ) = RuntimeConfig.load(
        "library",
        mapOf(
            "DATABASE_PASSWORD" to "test",
            "JWT_SECRET" to "x".repeat(32),
            "SERVICE_TOKEN" to secret,
            "RPC_DEADLINE_MS" to deadline.toString(),
        ),
    )

    @Test
    fun `adapter retries transient failure and maps generated response`() =
        runBlocking {
            var attempts = 0
            withBackend({
                attempts++
                if (attempts < 3) throw Status.UNAVAILABLE.asException()
                MediaSummary
                    .newBuilder()
                    .setId(it.id)
                    .setTotalUnits(12)
                    .build()
            }) { channel ->
                val result = GrpcMediaLookup(channel, config()).findById(id)
                assertEquals(id, result?.id)
                assertEquals(12, result?.totalUnits)
                assertEquals(3, attempts)
            }
        }

    @Test
    fun `not found is returned as missing without retry`() =
        runBlocking {
            var attempts = 0
            withBackend({
                attempts++
                throw Status.NOT_FOUND.asException()
            }) { channel ->
                assertNull(GrpcMediaLookup(channel, config()).findById(id))
                assertEquals(1, attempts)
            }
        }

    @Test
    fun `unauthenticated or malformed backend cannot satisfy business precondition`() =
        runBlocking {
            withBackend({
                MediaSummary
                    .newBuilder()
                    .setId(it.id)
                    .setTotalUnits(0)
                    .build()
            }) { channel ->
                assertFailsWith<LibraryDependencyUnavailableException> { GrpcMediaLookup(channel, config()).findById(id) }
                assertFailsWith<LibraryDependencyUnavailableException> {
                    GrpcMediaLookup(channel, config("wrong-token".repeat(4))).findById(id)
                }
            }
        }

    @Test
    fun `transport deadline maps to timeout without retry and cancels server coroutine`() =
        runBlocking {
            val cancelled = CompletableDeferred<Unit>()
            val calls = AtomicInteger()
            withBackend({
                calls.incrementAndGet()
                try {
                    awaitCancellation()
                } finally {
                    cancelled.complete(Unit)
                }
            }) { channel ->
                assertFailsWith<LibraryDependencyTimeoutException> {
                    GrpcMediaLookup(channel, config(deadline = 1_000)).findById(id)
                }
                withTimeout(5_000) { cancelled.await() }
                assertEquals(1, calls.get())
            }
        }

    @Test
    fun `caller cancellation reaches transport and server without retry`() =
        runBlocking {
            val entered = CompletableDeferred<Unit>()
            val cancelled = CompletableDeferred<Unit>()
            val calls = AtomicInteger()
            withBackend({
                calls.incrementAndGet()
                entered.complete(Unit)
                try {
                    awaitCancellation()
                } finally {
                    cancelled.complete(Unit)
                }
            }) { channel ->
                val request = async { GrpcMediaLookup(channel, config()).findById(id) }
                withTimeout(5_000) { entered.await() }
                request.cancelAndJoin()
                withTimeout(5_000) { cancelled.await() }
                assertEquals(1, calls.get())
            }
        }

    private suspend fun withBackend(
        action: suspend (GetMediaRequest) -> MediaSummary,
        test: suspend (io.grpc.Channel) -> Unit,
    ) {
        val name = InProcessServerBuilder.generateName()
        val server =
            InProcessServerBuilder
                .forName(name)
                .directExecutor()
                .intercept(GrpcServiceAuth(token))
                .addService(
                    object : CatalogServiceGrpcKt.CatalogServiceCoroutineImplBase() {
                        override suspend fun getMedia(request: GetMediaRequest) = action(request)
                    },
                ).build()
                .start()
        val channel = InProcessChannelBuilder.forName(name).directExecutor().build()
        try {
            test(channel)
        } finally {
            channel.shutdownNow()
            server.shutdownNow()
        }
    }
}
