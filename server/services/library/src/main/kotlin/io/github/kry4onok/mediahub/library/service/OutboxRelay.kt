package io.github.kry4onok.mediahub.library.service

import io.github.kry4onok.mediahub.library.infrastructure.persistence.JdbcOutboxStore
import io.github.kry4onok.mediahub.messaging.KafkaEventPublisher
import io.github.kry4onok.mediahub.messaging.LIBRARY_EVENTS_TOPIC
import io.github.kry4onok.mediahub.runtime.ServiceContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import kotlin.time.TimeSource

fun startOutboxRelay(context: ServiceContext) {
    context.scope.launch {
        val log = LoggerFactory.getLogger("OutboxRelay")
        val store = JdbcOutboxStore(context.database.dataSource, context.database.dispatcher)
        var lastPrune = TimeSource.Monotonic.markNow()
        while (currentCoroutineContext().isActive) {
            try {
                val publisher = KafkaEventPublisher(context.config.kafkaBootstrapServers)
                try {
                    while (currentCoroutineContext().isActive) {
                        val event = store.claim()
                        if (event == null) {
                            if (lastPrune.elapsedNow().inWholeSeconds >= 60) {
                                store.prunePublished()
                                lastPrune = TimeSource.Monotonic.markNow()
                            }
                            delay(200)
                            continue
                        }
                        try {
                            publisher.publish(LIBRARY_EVENTS_TOPIC, event.aggregateId.toString(), event.payload)
                            store.markPublished(event.id, event.claimToken)
                        } catch (cause: CancellationException) {
                            throw cause
                        } catch (cause: Exception) {
                            log.warn("Event {} not acknowledged; retained for retry", event.id, cause)
                            store.retryLater(event.id, event.claimToken)
                            delay(1_000)
                        }
                    }
                } finally {
                    withContext(NonCancellable) { publisher.close() }
                }
            } catch (cause: CancellationException) {
                throw cause
            } catch (cause: Exception) {
                log.warn("Outbox relay unavailable; restarting after backoff", cause)
                delay(1_000)
            }
        }
    }
}
