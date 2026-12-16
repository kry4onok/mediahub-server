package io.github.kry4onok.mediahub.runtime

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.slf4j.LoggerFactory
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean

class ServiceContext(
    val config: RuntimeConfig,
) : AutoCloseable {
    val database = ServiceDatabase.open(config)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(4))
    private val closers = ArrayDeque<AutoCloseable>()
    private val closed = AtomicBoolean(false)

    fun <T : AutoCloseable> track(resource: T): T = resource.also { closers.addFirst(it) }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runBlocking {
            if (withTimeoutOrNull(5_000) {
                    scope.coroutineContext[Job]?.cancelAndJoin()
                    true
                } == null
            ) {
                LoggerFactory
                    .getLogger(
                        ServiceContext::class.java,
                    ).warn("Worker shutdown budget exhausted; unacknowledged work will replay")
            }
        }
        try {
            for (resource in closers) {
                try {
                    resource.close()
                } catch (cause: Exception) {
                    LoggerFactory.getLogger(ServiceContext::class.java).error("Resource shutdown failed", cause)
                }
            }
        } finally {
            database.close()
        }
    }
}

fun runService(
    name: String,
    classify: (Throwable) -> ApiError?,
    module: Application.(ServiceContext) -> Unit,
) {
    val context = ServiceContext(RuntimeConfig.load(name))
    val stopped = CountDownLatch(1)
    val server =
        embeddedServer(Netty, host = "0.0.0.0", port = context.config.httpPort) {
            configureApi(context.config, classify)
            routing {
                get("/health") { call.respondText("MediaHub server is running") }
                get("/health/live") { call.respondText("alive") }
                get("/health/ready") {
                    val ready =
                        try {
                            context.database.ready()
                        } catch (cause: CancellationException) {
                            throw cause
                        } catch (_: Exception) {
                            false
                        }
                    call.respond(if (ready) HttpStatusCode.OK else HttpStatusCode.ServiceUnavailable, if (ready) "ready" else "unavailable")
                }
            }
            module(context)
        }

    server.engineConfig.apply {
        shutdownGracePeriod = 1_000
        shutdownTimeout = 7_000
    }
    // EmbeddedServer owns the JVM signal hook. A second hook can race Netty.stop().
    server.monitor.subscribe(ApplicationStopped) {
        try {
            context.close()
        } finally {
            stopped.countDown()
        }
    }
    try {
        server.start(wait = false)
        stopped.await()
    } catch (cause: Throwable) {
        server.stop(1_000, 7_000)
        throw cause
    } finally {
        context.close()
    }
}
