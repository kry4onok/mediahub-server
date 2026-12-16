package io.github.kry4onok.mediahub.catalog.service

import io.github.kry4onok.mediahub.catalog.domain.RatingContribution
import io.github.kry4onok.mediahub.catalog.port.RatingProjection
import io.github.kry4onok.mediahub.contracts.LibraryEntryChanged
import io.github.kry4onok.mediahub.contracts.eventJson
import io.github.kry4onok.mediahub.messaging.KafkaEventPublisher
import io.github.kry4onok.mediahub.messaging.LIBRARY_EVENTS_DLQ
import io.github.kry4onok.mediahub.messaging.LIBRARY_EVENTS_TOPIC
import io.github.kry4onok.mediahub.runtime.RuntimeConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.clients.consumer.KafkaConsumer
import org.apache.kafka.clients.consumer.OffsetAndMetadata
import org.apache.kafka.common.serialization.StringDeserializer
import org.slf4j.LoggerFactory
import java.time.Duration
import java.util.UUID

class RatingConsumer(
    private val config: RuntimeConfig,
    private val projection: RatingProjection,
) {
    private val log = LoggerFactory.getLogger(RatingConsumer::class.java)

    suspend fun run() {
        while (currentCoroutineContext().isActive) {
            try {
                consume()
            } catch (cause: CancellationException) {
                throw cause
            } catch (cause: Exception) {
                log.warn("Rating consumer unavailable; restarting after backoff", cause)
                delay(1_000)
            }
        }
    }

    private suspend fun consume() {
        val consumer =
            KafkaConsumer<String, String>(
                mapOf(
                    "bootstrap.servers" to config.kafkaBootstrapServers,
                    "group.id" to config.kafkaConsumerGroup,
                    "key.deserializer" to StringDeserializer::class.java.name,
                    "value.deserializer" to StringDeserializer::class.java.name,
                    "auto.offset.reset" to "earliest",
                    "enable.auto.commit" to "false",
                    "max.poll.records" to "10",
                    "max.poll.interval.ms" to "300000",
                    "default.api.timeout.ms" to "5000",
                    "request.timeout.ms" to "4000",
                ),
            )
        try {
            val publisher = KafkaEventPublisher(config.kafkaBootstrapServers)
            try {
                consumer.subscribe(listOf(LIBRARY_EVENTS_TOPIC))
                while (currentCoroutineContext().isActive) {
                    val records = consumer.poll(Duration.ofMillis(500))
                    var failed = false
                    for (partition in records.partitions()) {
                        if (!currentCoroutineContext().isActive) break
                        for (record in records.records(partition)) {
                            if (!currentCoroutineContext().isActive) break
                            try {
                                apply(record, publisher)
                                consumer.commitSync(mapOf(partition to OffsetAndMetadata(record.offset() + 1)), Duration.ofSeconds(2))
                            } catch (cause: CancellationException) {
                                throw cause
                            } catch (cause: Exception) {
                                log.warn(
                                    "Rating event at {}:{}:{} not committed; will retry",
                                    record.topic(),
                                    record.partition(),
                                    record.offset(),
                                    cause,
                                )
                                consumer.seek(partition, record.offset())
                                failed = true
                                break
                            }
                        }
                    }
                    if (failed) delay(1_000)
                }
            } finally {
                withContext(NonCancellable) { publisher.close() }
            }
        } finally {
            withContext(NonCancellable) { consumer.close(Duration.ofSeconds(2)) }
        }
    }

    private suspend fun apply(
        record: ConsumerRecord<String, String>,
        publisher: KafkaEventPublisher,
    ) {
        try {
            val event =
                eventJson.decodeFromString<LibraryEntryChanged>(
                    record.value() ?: throw IllegalArgumentException("Event payload is null"),
                )
            projection.apply(
                RatingContribution(
                    UUID.fromString(event.entryId),
                    UUID.fromString(event.mediaId),
                    event.aggregateVersion,
                    event.rating,
                    event.deleted,
                ),
            )
        } catch (cause: IllegalArgumentException) {
            val deadLetter =
                DeadLetter(
                    record.topic(),
                    record.partition(),
                    record.offset(),
                    record.value(),
                    cause.message?.take(200) ?: "Invalid event",
                )
            publisher.publish(LIBRARY_EVENTS_DLQ, record.key(), eventJson.encodeToString(deadLetter))
            log.warn("Invalid event at {}:{}:{} delivered to DLQ", record.topic(), record.partition(), record.offset())
        }
    }
}

@Serializable
private data class DeadLetter(
    val sourceTopic: String,
    val sourcePartition: Int,
    val sourceOffset: Long,
    val payload: String?,
    val reason: String,
)
