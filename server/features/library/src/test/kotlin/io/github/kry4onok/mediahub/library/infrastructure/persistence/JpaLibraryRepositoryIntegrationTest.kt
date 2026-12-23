package io.github.kry4onok.mediahub.library.infrastructure.persistence

import io.github.kry4onok.mediahub.library.domain.LibraryEntry
import io.github.kry4onok.mediahub.library.domain.LibraryStatus
import io.github.kry4onok.mediahub.library.port.LibraryConcurrentModificationException
import io.github.kry4onok.mediahub.library.port.LibraryEntryConflictException
import jakarta.persistence.EntityManagerFactory
import jakarta.persistence.Persistence
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.flywaydb.core.Flyway
import org.postgresql.ds.PGSimpleDataSource
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.sql.Connection
import java.time.Instant
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Testcontainers
class JpaLibraryRepositoryIntegrationTest {
    private lateinit var entityManagerFactory: EntityManagerFactory
    private lateinit var dataSource: PGSimpleDataSource
    private lateinit var repository: JpaLibraryRepository

    @BeforeTest
    fun setUp() {
        Flyway
            .configure()
            .dataSource(postgres.jdbcUrl, postgres.username, postgres.password)
            .locations("classpath:db/migration/library")
            .load()
            .migrate()

        dataSource =
            PGSimpleDataSource().apply {
                setURL(postgres.jdbcUrl)
                user = postgres.username
                password = postgres.password
                applicationName = "library-concurrency-tests"
            }
        entityManagerFactory =
            Persistence.createEntityManagerFactory(
                "mediahub",
                mapOf("jakarta.persistence.nonJtaDataSource" to dataSource),
            )
        repository = JpaLibraryRepository(entityManagerFactory)
    }

    @AfterTest
    fun tearDown() {
        entityManagerFactory.close()
    }

    @Test
    fun favoritesPersistIdempotentlyUnderConcurrencyAndSurviveProgressDeletion(): Unit =
        runBlocking {
            val entry = freshEntry()
            repository.create(entry)
            val favorites = JdbcFavoriteRepository(dataSource)
            val favorite =
                io.github.kry4onok.mediahub.library.domain
                    .Favorite(entry.userId, entry.mediaId, Instant.now())
            coroutineScope { (1..8).map { async(Dispatchers.IO) { favorites.put(favorite) } }.forEach { it.await() } }
            assertEquals(1, favorites.list(entry.userId, 20, 0).size)
            assertNull(favorites.find(UUID.randomUUID(), entry.mediaId))
            repository.delete(entry.id, entry.userId)
            val reopened = JdbcFavoriteRepository(dataSource)
            assertEquals(entry.mediaId, reopened.find(entry.userId, entry.mediaId)?.mediaId)
            reopened.remove(UUID.randomUUID(), entry.mediaId)
            assertEquals(1, reopened.list(entry.userId, 20, 0).size)
            reopened.remove(entry.userId, entry.mediaId)
            reopened.remove(entry.userId, entry.mediaId)
            assertNull(reopened.find(entry.userId, entry.mediaId))
        }

    @Test
    fun `create update filter and delete library entry`(): Unit =
        runBlocking {
            val entry =
                LibraryEntry(
                    id = UUID.fromString("ff4b0f18-b761-4b13-9578-767535767e67"),
                    userId = UUID.fromString("53dcda8d-af97-40ba-b082-b716c54a4560"),
                    mediaId = UUID.fromString("66307dae-fac7-447a-8939-61c09e9fbc79"),
                    status = LibraryStatus.PLANNED,
                    progress = 0,
                    rating = null,
                    version = 0,
                    createdAt = Instant.parse("2026-10-22T10:00:00Z"),
                    updatedAt = Instant.parse("2026-10-22T10:00:00Z"),
                )

            val created = repository.create(entry)
            assertEquals(entry, created)
            assertEquals(entry, repository.findByUserAndMedia(entry.userId, entry.mediaId))
            assertFailsWith<LibraryEntryConflictException> {
                repository.create(entry.copy(id = UUID.randomUUID()))
            }

            val updated =
                repository.update(
                    created.copy(
                        status = LibraryStatus.COMPLETED,
                        progress = 12,
                        rating = 9,
                        updatedAt = Instant.parse("2026-10-22T11:00:00Z"),
                    ),
                )
            assertEquals(1, updated.version)
            assertEquals(
                listOf(updated),
                repository.findAllForUser(
                    entry.userId,
                    LibraryStatus.COMPLETED,
                    minimumRating = 8,
                    limit = 20,
                    offset = 0,
                ),
            )
            assertFailsWith<LibraryConcurrentModificationException> {
                repository.update(created.copy(status = LibraryStatus.ON_HOLD))
            }

            assertTrue(repository.delete(entry.id, entry.userId))
            assertNull(repository.findByIdForUser(entry.id, entry.userId))
        }

    @Test
    fun `mutations append versioned snapshots in the same transaction`(): Unit =
        runBlocking {
            val entry = freshEntry()
            repository.create(entry)
            repository.update(entry.copy(rating = 9))
            repository.delete(entry.id, entry.userId)
            val payloads =
                dataSource.connection.use { connection ->
                    connection
                        .prepareStatement(
                            "SELECT payload FROM library.outbox WHERE aggregate_id = ? ORDER BY aggregate_version",
                        ).use { statement ->
                            statement.setObject(1, entry.id)
                            statement.executeQuery().use { result -> buildList { while (result.next()) add(result.getString(1)) } }
                        }
                }
            assertEquals(3, payloads.size)
            val events =
                payloads.map {
                    kotlinx.serialization.json.Json
                        .parseToJsonElement(it)
                        .jsonObject
                }
            assertEquals(listOf(0L, 1L, 2L), events.map { it.getValue("aggregateVersion").jsonPrimitive.long })
            assertEquals(listOf(false, false, true), events.map { it.getValue("deleted").jsonPrimitive.boolean })
            assertEquals(9, events[1].getValue("rating").jsonPrimitive.int)
            assertEquals(kotlinx.serialization.json.JsonNull, events[0]["rating"])
        }

    @Test
    fun `outbox failure rolls back the business mutation`(): Unit =
        runBlocking {
            val entry = freshEntry()
            dataSource.connection.use { connection ->
                connection.createStatement().use { statement ->
                    statement.execute(
                        """
CREATE FUNCTION library.reject_outbox() RETURNS trigger LANGUAGE plpgsql
AS 'BEGIN RAISE EXCEPTION ''outbox failure''; END;'
                        """.trimIndent(),
                    )
                    statement.execute(
                        "CREATE TRIGGER reject_outbox BEFORE INSERT ON library.outbox FOR EACH ROW EXECUTE FUNCTION library.reject_outbox()",
                    )
                }
            }
            try {
                assertFailsWith<Exception> { repository.create(entry) }
                assertNull(repository.findByIdForUser(entry.id, entry.userId))
            } finally {
                dataSource.connection.use { connection ->
                    connection.createStatement().use { statement ->
                        statement.execute("DROP TRIGGER reject_outbox ON library.outbox")
                        statement.execute("DROP FUNCTION library.reject_outbox()")
                    }
                }
            }
        }

    @Test
    fun `relay leases prevent stale worker from acknowledging reclaimed event`(): Unit =
        runBlocking {
            dataSource.connection.use { it.createStatement().use { sql -> sql.execute("TRUNCATE library.outbox") } }
            val entry = freshEntry()
            repository.create(entry)
            val store = JdbcOutboxStore(dataSource)
            val first = requireNotNull(store.claim(5_000))
            assertNull(store.claim(5_000))
            assertTrue(!store.markPublished(first.id, UUID.randomUUID()))
            dataSource.connection.use { connection ->
                connection.prepareStatement("UPDATE library.outbox SET claimed_until = now() - interval '1 second' WHERE id = ?").use {
                    it.setObject(1, first.id)
                    it.executeUpdate()
                }
            }
            val reclaimed = requireNotNull(store.claim(5_000))
            assertEquals(first.id, reclaimed.id)
            assertTrue(first.claimToken != reclaimed.claimToken)
            assertTrue(!store.markPublished(first.id, first.claimToken))
            assertTrue(store.markPublished(reclaimed.id, reclaimed.claimToken))
            assertNull(store.claim(5_000))
        }

    @Test
    fun `concurrent duplicate creates persist one entry and one event`() =
        runBlocking {
            val entry = freshEntry()
            val results =
                race(
                    lock = { it.createStatement().use { sql -> sql.execute("LOCK TABLE library.library_items IN SHARE MODE") } },
                    first = { repository.create(entry) },
                    second = { repository.create(entry.copy(id = UUID.randomUUID())) },
                )
            assertEquals(1, results.count { it.isSuccess })
            assertTrue(results.single { it.isFailure }.exceptionOrNull() is LibraryEntryConflictException)
            val stored = requireNotNull(repository.findByUserAndMedia(entry.userId, entry.mediaId))
            assertEquals(results.single { it.isSuccess }.getOrThrow(), stored)
            assertEquals(listOf(0L to false), events(stored.id))
            val failedId = if (stored.id == entry.id) null else entry.id
            failedId?.let { assertEquals(emptyList(), events(it)) }
            dataSource.connection.use { connection ->
                connection.prepareStatement("SELECT count(*) FROM library.outbox WHERE payload->>'mediaId' = ?").use {
                    it.setString(1, entry.mediaId.toString())
                    it.executeQuery().use { rows ->
                        rows.next()
                        assertEquals(1, rows.getInt(1))
                    }
                }
            }
        }

    @Test
    fun `concurrent updates commit one version and its matching outbox snapshot`() =
        runBlocking {
            val entry = repository.create(freshEntry())
            val results =
                race(
                    lock = { lockEntry(it, entry.id) },
                    first = { repository.update(entry.copy(rating = 7)) },
                    second = { repository.update(entry.copy(rating = 9)) },
                )
            assertEquals(1, results.count { it.isSuccess })
            assertTrue(results.single { it.isFailure }.exceptionOrNull() is LibraryConcurrentModificationException)
            val winner = results.single { it.isSuccess }.getOrThrow()
            assertEquals(1L, winner.version)
            assertEquals(winner, repository.findByIdForUser(entry.id, entry.userId))
            assertEquals(listOf(0L to false, 1L to false), events(entry.id))
            dataSource.connection.use { connection ->
                connection
                    .prepareStatement(
                        "SELECT (payload->>'rating')::int FROM library.outbox WHERE aggregate_id = ? AND aggregate_version = 1",
                    ).use {
                        it.setObject(1, entry.id)
                        it.executeQuery().use { rows ->
                            rows.next()
                            assertEquals(winner.rating, rows.getInt(1))
                        }
                    }
            }
        }

    @Test
    fun `concurrent update and delete preserve one winner and newer final tombstone`() =
        runBlocking {
            val entry = repository.create(freshEntry())
            val results =
                race<Any>(
                    lock = { lockEntry(it, entry.id) },
                    first = { repository.update(entry.copy(rating = 8)) },
                    second = { repository.delete(entry.id, entry.userId) },
                )
            assertEquals(1, results.count { it.isSuccess })
            assertTrue(results.single { it.isFailure }.exceptionOrNull() is LibraryConcurrentModificationException)
            val stored = repository.findByIdForUser(entry.id, entry.userId)
            if (stored != null) {
                assertEquals(1L, stored.version)
                assertEquals(8, stored.rating)
                assertTrue(repository.delete(entry.id, entry.userId))
                assertEquals(listOf(0L to false, 1L to false, 2L to true), events(entry.id))
            } else {
                assertEquals(true, results.single { it.isSuccess }.getOrThrow())
                assertEquals(listOf(0L to false, 1L to true), events(entry.id))
            }
            assertNull(repository.findByIdForUser(entry.id, entry.userId))
        }

    private suspend fun <T> race(
        lock: (Connection) -> Unit,
        first: suspend () -> T,
        second: suspend () -> T,
    ): List<Result<T>> =
        coroutineScope {
            dataSource.connection.use { blocker ->
                blocker.autoCommit = false
                lock(blocker)
                val left = async(Dispatchers.IO) { runCatching { first() } }
                val right = async(Dispatchers.IO) { runCatching { second() } }
                try {
                    // Both actual SQL mutations must be waiting on our database lock before release.
                    withTimeout(10_000) {
                        while (true) {
                            val waiting =
                                dataSource.connection.use { connection ->
                                    connection.createStatement().use { sql ->
                                        sql.queryTimeout = 2
                                        sql
                                            .executeQuery(
                                                "SELECT count(*) FROM pg_stat_activity WHERE application_name = 'library-concurrency-tests' AND wait_event_type = 'Lock' AND query LIKE '%library_items%'",
                                            ).use {
                                                it.next()
                                                it.getInt(1)
                                            }
                                    }
                                }
                            if (waiting == 2) break
                            delay(20)
                        }
                    }
                } finally {
                    blocker.rollback()
                }
                listOf(left.await(), right.await())
            }
        }

    private fun lockEntry(
        connection: Connection,
        id: UUID,
    ) {
        connection.prepareStatement("SELECT id FROM library.library_items WHERE id = ? FOR UPDATE").use {
            it.setObject(1, id)
            it.executeQuery().use { rows -> assertTrue(rows.next()) }
        }
    }

    private fun events(id: UUID): List<Pair<Long, Boolean>> =
        dataSource.connection.use { connection ->
            connection
                .prepareStatement(
                    "SELECT aggregate_version, (payload->>'deleted')::boolean FROM library.outbox WHERE aggregate_id = ? ORDER BY aggregate_version",
                ).use {
                    it.setObject(1, id)
                    it.executeQuery().use { rows -> buildList { while (rows.next()) add(rows.getLong(1) to rows.getBoolean(2)) } }
                }
        }

    private fun freshEntry() =
        LibraryEntry(
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            LibraryStatus.PLANNED,
            0,
            null,
            0,
            Instant.parse("2026-10-22T10:00:00Z"),
            Instant.parse("2026-10-22T10:00:00Z"),
        )

    private companion object {
        @Container
        @JvmStatic
        val postgres = PostgreSQLContainer(System.getenv("TEST_POSTGRES_IMAGE") ?: "postgres:17.11-alpine3.24")
    }
}
