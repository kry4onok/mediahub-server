package io.github.kry4onok.mediahub.catalog.service

import io.github.kry4onok.mediahub.catalog.domain.RatingContribution
import io.github.kry4onok.mediahub.catalog.infrastructure.persistence.JpaRatingProjection
import io.github.kry4onok.mediahub.catalog.port.RatingProjection
import io.github.kry4onok.mediahub.contracts.LibraryEntryChanged
import io.github.kry4onok.mediahub.contracts.eventJson
import io.github.kry4onok.mediahub.messaging.KafkaEventPublisher
import io.github.kry4onok.mediahub.runtime.RuntimeConfig
import jakarta.persistence.Persistence
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import org.apache.kafka.clients.admin.AdminClient
import org.apache.kafka.clients.admin.NewTopic
import org.apache.kafka.clients.consumer.KafkaConsumer
import org.apache.kafka.clients.consumer.OffsetAndMetadata
import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.common.TopicPartition
import org.apache.kafka.common.serialization.StringDeserializer
import org.apache.kafka.common.serialization.StringSerializer
import org.flywaydb.core.Flyway
import org.postgresql.ds.PGSimpleDataSource
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.kafka.KafkaContainer
import org.testcontainers.postgresql.PostgreSQLContainer
import java.time.Duration
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@Testcontainers
class RatingConsumerIntegrationTest {
    private val topic = "library.entry-changed.v1"
    private val dlq = "$topic.dlq"

    private fun config(group: String) =
        RuntimeConfig.load(
            "catalog",
            mapOf(
                "DATABASE_PASSWORD" to "test",
                "JWT_SECRET" to "x".repeat(32),
                "SERVICE_TOKEN" to "s".repeat(32),
                "KAFKA_BOOTSTRAP_SERVERS" to kafka.bootstrapServers,
                "KAFKA_CONSUMER_GROUP" to group,
            ),
        )

    private fun topics() {
        AdminClient.create(mapOf("bootstrap.servers" to kafka.bootstrapServers)).use { admin ->
            val present = admin.listTopics().names().get(10, TimeUnit.SECONDS)
            val missing = listOf(topic, dlq).filter { it !in present }.map { NewTopic(it, 1, 1) }
            if (missing.isNotEmpty()) admin.createTopics(missing).all().get(10, TimeUnit.SECONDS)
        }
    }

    @Test
    fun `failed projection is redelivered before offset acknowledgment`() =
        runBlocking {
            topics()
            val entry = UUID.randomUUID()
            val event =
                LibraryEntryChanged(
                    1,
                    UUID.randomUUID().toString(),
                    entry.toString(),
                    UUID.randomUUID().toString(),
                    2,
                    9,
                    false,
                    "2026-12-16T12:00:00Z",
                )
            val failed = AtomicBoolean(false)
            val applied = ConcurrentLinkedQueue<RatingContribution>()
            val group = "retry-${UUID.randomUUID()}"
            val projection =
                RatingProjection {
                    if (it.entryId == entry && failed.compareAndSet(false, true)) error("temporary database failure")
                    applied.add(it)
                }
            val worker = launch(Dispatchers.IO) { RatingConsumer(config(group), projection).run() }
            try {
                KafkaEventPublisher(kafka.bootstrapServers).use { publisher ->
                    val metadata = publisher.publish(topic, entry.toString(), eventJson.encodeToString(event))
                    withTimeout(30_000) { while (applied.none { it.entryId == entry }) delay(100) }
                    assertEquals(9, applied.single { it.entryId == entry }.rating)
                    assertTrue(failed.get())
                    awaitOffset(group, metadata.partition(), metadata.offset() + 1)
                }
            } finally {
                worker.cancelAndJoin()
            }
        }

    @Test
    fun `poison event reaches acknowledged dead letter topic`() =
        runBlocking {
            topics()
            val raw = "malformed-${UUID.randomUUID()}"
            val group = "poison-${UUID.randomUUID()}"
            val worker = launch(Dispatchers.IO) { RatingConsumer(config(group), RatingProjection { }).run() }
            try {
                KafkaEventPublisher(kafka.bootstrapServers).use { publisher ->
                    val metadata = publisher.publish(topic, UUID.randomUUID().toString(), raw)
                    KafkaConsumer<String, String>(
                        mapOf(
                            "bootstrap.servers" to kafka.bootstrapServers,
                            "group.id" to UUID.randomUUID().toString(),
                            "auto.offset.reset" to "earliest",
                            "enable.auto.commit" to "false",
                            "key.deserializer" to StringDeserializer::class.java.name,
                            "value.deserializer" to StringDeserializer::class.java.name,
                        ),
                    ).use { consumer ->
                        consumer.subscribe(listOf(dlq))
                        withTimeout(30_000) {
                            var found = false
                            while (!found) {
                                delay(10)
                                found = consumer.poll(Duration.ofMillis(200)).any { it.value().contains(raw) }
                            }
                        }
                    }
                    awaitOffset(group, metadata.partition(), metadata.offset() + 1)
                }
            } finally {
                worker.cancelAndJoin()
            }
        }

    @Test
    fun `null event payload reaches dead letter topic`() =
        runBlocking {
            topics()
            val key = UUID.randomUUID().toString()
            val worker = launch(Dispatchers.IO) { RatingConsumer(config("null-${UUID.randomUUID()}"), RatingProjection { }).run() }
            try {
                KafkaProducer<String, String>(
                    mapOf(
                        "bootstrap.servers" to kafka.bootstrapServers,
                        "key.serializer" to StringSerializer::class.java.name,
                        "value.serializer" to StringSerializer::class.java.name,
                    ),
                ).use { it.send(ProducerRecord(topic, key, null)).get(10, TimeUnit.SECONDS) }
                KafkaConsumer<String, String>(
                    mapOf(
                        "bootstrap.servers" to kafka.bootstrapServers,
                        "group.id" to UUID.randomUUID().toString(),
                        "auto.offset.reset" to "earliest",
                        "enable.auto.commit" to "false",
                        "key.deserializer" to StringDeserializer::class.java.name,
                        "value.deserializer" to StringDeserializer::class.java.name,
                    ),
                ).use { consumer ->
                    consumer.subscribe(listOf(dlq))
                    withTimeout(15_000) {
                        var found = false
                        while (!found) {
                            delay(10)
                            found =
                                consumer.poll(Duration.ofMillis(200)).any {
                                    it.key() == key && eventJson.parseToJsonElement(it.value()).jsonObject["payload"] == JsonNull
                                }
                        }
                    }
                }
            } finally {
                worker.cancelAndJoin()
            }
        }

    @Test
    fun `committed projection replays after cancellation before offset without double counting`() =
        runBlocking {
            topics()
            val source =
                PGSimpleDataSource().apply {
                    setURL(postgres.jdbcUrl)
                    user = postgres.username
                    password = postgres.password
                }
            Flyway
                .configure()
                .dataSource(source)
                .locations("classpath:db/migration/catalog")
                .load()
                .migrate()
            Persistence.createEntityManagerFactory("mediahub", mapOf("jakarta.persistence.nonJtaDataSource" to source)).use { factory ->
                val entry = UUID.randomUUID()
                val event =
                    LibraryEntryChanged(
                        1,
                        UUID.randomUUID().toString(),
                        entry.toString(),
                        UUID.randomUUID().toString(),
                        2,
                        9,
                        false,
                        "2026-12-16T12:00:00Z",
                    )
                val projection = JpaRatingProjection(factory)
                val committed = CompletableDeferred<Unit>()
                val deliveries = AtomicInteger()
                val group = "commit-window-${UUID.randomUUID()}"
                val worker =
                    launch(Dispatchers.IO) {
                        RatingConsumer(
                            config(group),
                            RatingProjection {
                                projection.apply(it)
                                if (it.entryId == entry) {
                                    deliveries.incrementAndGet()
                                    committed.complete(Unit)
                                    awaitCancellation()
                                }
                            },
                        ).run()
                    }
                val metadata =
                    KafkaEventPublisher(
                        kafka.bootstrapServers,
                    ).use { it.publish(topic, entry.toString(), eventJson.encodeToString(event)) }
                try {
                    withTimeout(30_000) { committed.await() }
                    assertTrue(committedOffset(group) <= metadata.offset())
                } finally {
                    worker.cancelAndJoin()
                }
                val replay =
                    launch(Dispatchers.IO) {
                        RatingConsumer(
                            config(group),
                            RatingProjection {
                                projection.apply(it)
                                if (it.entryId == entry) deliveries.incrementAndGet()
                            },
                        ).run()
                    }
                try {
                    awaitOffset(group, metadata.partition(), metadata.offset() + 1)
                    assertEquals(2, deliveries.get())
                    source.connection.use { connection ->
                        connection
                            .prepareStatement(
                                "SELECT count(*), avg(rating), max(aggregate_version) FROM catalog.rating_contributions WHERE entry_id = ? AND NOT deleted",
                            ).use {
                                it.setObject(1, entry)
                                it.executeQuery().use { rows ->
                                    rows.next()
                                    assertEquals(1, rows.getInt(1))
                                    assertEquals(9.0, rows.getDouble(2))
                                    assertEquals(2L, rows.getLong(3))
                                }
                            }
                    }
                } finally {
                    replay.cancelAndJoin()
                }
            }
        }

    @Test
    fun `failed dead letter publication does not advance source offset`() =
        runBlocking {
            topics()
            AdminClient.create(mapOf("bootstrap.servers" to kafka.bootstrapServers)).use { admin ->
                admin.deleteTopics(listOf(dlq)).all().get(10, TimeUnit.SECONDS)
                val group = "missing-dlq-${UUID.randomUUID()}"
                val raw = "undeliverable-${UUID.randomUUID()}"
                val metadata = KafkaEventPublisher(kafka.bootstrapServers).use { it.publish(topic, UUID.randomUUID().toString(), raw) }
                val partition = TopicPartition(topic, metadata.partition())
                admin
                    .alterConsumerGroupOffsets(
                        group,
                        mapOf(partition to OffsetAndMetadata(metadata.offset())),
                    ).all()
                    .get(10, TimeUnit.SECONDS)
                val worker = launch(Dispatchers.IO) { RatingConsumer(config(group), RatingProjection { }).run() }
                try {
                    withTimeout(30_000) {
                        while (runCatching {
                                admin
                                    .describeConsumerGroups(
                                        listOf(group),
                                    ).describedGroups()
                                    .getValue(group)
                                    .get(5, TimeUnit.SECONDS)
                                    .members()
                                    .isNotEmpty()
                            }.getOrDefault(false).not()
                        ) {
                            delay(100)
                        }
                    }
                    // Exceeds max.block.ms and retry backoff: publication must have failed while the broker stays up.
                    delay(6_500)
                    assertTrue(dlq !in admin.listTopics().names().get(5, TimeUnit.SECONDS))
                    assertEquals(metadata.offset(), committedOffset(group))
                    admin.createTopics(listOf(NewTopic(dlq, 1, 1))).all().get(10, TimeUnit.SECONDS)
                    KafkaConsumer<String, String>(
                        mapOf(
                            "bootstrap.servers" to kafka.bootstrapServers,
                            "key.deserializer" to StringDeserializer::class.java.name,
                            "value.deserializer" to StringDeserializer::class.java.name,
                            "enable.auto.commit" to "false",
                        ),
                    ).use { consumer ->
                        consumer.assign(listOf(TopicPartition(dlq, 0)))
                        consumer.seekToBeginning(listOf(TopicPartition(dlq, 0)))
                        withTimeout(30_000) {
                            var delivered = false
                            while (!delivered) {
                                delay(10)
                                delivered = consumer.poll(Duration.ofMillis(200)).any { it.value().contains(raw) }
                            }
                        }
                    }
                    awaitOffset(group, metadata.partition(), metadata.offset() + 1)
                } finally {
                    worker.cancelAndJoin()
                    if (dlq !in admin.listTopics().names().get(5, TimeUnit.SECONDS)) {
                        admin.createTopics(listOf(NewTopic(dlq, 1, 1))).all().get(10, TimeUnit.SECONDS)
                    }
                }
            }
        }

    private fun committedOffset(group: String): Long =
        AdminClient.create(mapOf("bootstrap.servers" to kafka.bootstrapServers)).use {
            it
                .listConsumerGroupOffsets(group)
                .partitionsToOffsetAndMetadata()
                .get(5, TimeUnit.SECONDS)[TopicPartition(topic, 0)]
                ?.offset() ?: 0
        }

    private suspend fun awaitOffset(
        group: String,
        partition: Int,
        expected: Long,
    ) {
        AdminClient.create(mapOf("bootstrap.servers" to kafka.bootstrapServers)).use { admin ->
            withTimeout(30_000) {
                while (true) {
                    val offset =
                        admin
                            .listConsumerGroupOffsets(group)
                            .partitionsToOffsetAndMetadata()
                            .get(5, TimeUnit.SECONDS)[TopicPartition(topic, partition)]
                            ?.offset() ?: 0
                    if (offset >= expected) break
                    delay(100)
                }
            }
        }
    }

    private companion object {
        @Container
        @JvmStatic
        val kafka = KafkaContainer("apache/kafka:3.9.2").withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false")

        @Container
        @JvmStatic
        val postgres = PostgreSQLContainer("postgres:17.11-alpine3.24")
    }
}
