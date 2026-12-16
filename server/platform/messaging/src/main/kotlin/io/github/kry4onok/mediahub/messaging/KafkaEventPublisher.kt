package io.github.kry4onok.mediahub.messaging

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.clients.producer.RecordMetadata
import org.apache.kafka.common.serialization.StringSerializer
import java.time.Duration
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

const val LIBRARY_EVENTS_TOPIC = "library.entry-changed.v1"
const val LIBRARY_EVENTS_DLQ = "library.entry-changed.v1.dlq"

class KafkaEventPublisher(
    bootstrapServers: String,
) : AutoCloseable {
    private val producer =
        KafkaProducer<String, String>(
            mapOf(
                "bootstrap.servers" to bootstrapServers,
                "key.serializer" to StringSerializer::class.java.name,
                "value.serializer" to StringSerializer::class.java.name,
                "acks" to "all",
                "enable.idempotence" to "true",
                "delivery.timeout.ms" to "5000",
                "request.timeout.ms" to "3000",
                "max.block.ms" to "3000",
            ),
        )

    suspend fun publish(
        topic: String,
        key: String?,
        value: String,
    ): RecordMetadata =
        withContext(Dispatchers.IO) {
            suspendCancellableCoroutine { continuation ->
                try {
                    producer.send(ProducerRecord(topic, key, value)) { metadata, error ->
                        if (error == null) continuation.resume(metadata) else continuation.resumeWithException(error)
                    }
                } catch (cause: Exception) {
                    continuation.resumeWithException(cause)
                }
            }
        }

    override fun close() {
        producer.close(Duration.ofSeconds(2))
    }
}
