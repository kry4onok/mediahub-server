package io.github.kry4onok.mediahub.catalog.infrastructure.persistence

import io.github.kry4onok.mediahub.catalog.domain.MediaItem
import io.github.kry4onok.mediahub.catalog.domain.MediaProvider
import io.github.kry4onok.mediahub.catalog.domain.MediaType
import io.github.kry4onok.mediahub.catalog.port.MediaExternalReferenceConflictException
import jakarta.persistence.EntityManagerFactory
import jakarta.persistence.Persistence
import kotlinx.coroutines.runBlocking
import org.flywaydb.core.Flyway
import org.postgresql.ds.PGSimpleDataSource
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.time.Instant
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

@Testcontainers
class JpaMediaRepositoryIntegrationTest {
    private lateinit var entityManagerFactory: EntityManagerFactory
    private lateinit var repository: JpaMediaRepository

    @BeforeTest
    fun setUp() {
        Flyway
            .configure()
            .dataSource(postgres.jdbcUrl, postgres.username, postgres.password)
            .locations("classpath:db/migration/catalog")
            .load()
            .migrate()

        val dataSource =
            PGSimpleDataSource().apply {
                setURL(postgres.jdbcUrl)
                user = postgres.username
                password = postgres.password
            }
        entityManagerFactory =
            Persistence.createEntityManagerFactory(
                "mediahub",
                mapOf("jakarta.persistence.nonJtaDataSource" to dataSource),
            )
        repository = JpaMediaRepository(entityManagerFactory)
    }

    @AfterTest
    fun tearDown() {
        entityManagerFactory.close()
    }

    @Test
    fun `create find and search media item`(): Unit =
        runBlocking {
            val media =
                MediaItem(
                    id = UUID.fromString("95f9d47f-39c4-4517-a951-7639fb728302"),
                    provider = MediaProvider.TMDB,
                    externalId = "1399",
                    type = MediaType.SERIES,
                    title = "Game of Thrones",
                    totalUnits = 73,
                    externalRating = 8.4,
                    createdAt = Instant.parse("2026-10-22T10:00:00Z"),
                )

            assertEquals(media, repository.create(media))
            assertEquals(media, repository.findById(media.id))
            assertEquals(media, repository.findByExternalReference(MediaProvider.TMDB, "1399"))
            assertEquals(listOf(media), repository.search(MediaType.SERIES, "thrones", 20, 0))
            assertNull(repository.findById(UUID.randomUUID()))
            assertFailsWith<MediaExternalReferenceConflictException> {
                repository.create(media.copy(id = UUID.randomUUID()))
            }
        }

    private companion object {
        @Container
        @JvmStatic
        val postgres = PostgreSQLContainer(System.getenv("TEST_POSTGRES_IMAGE") ?: "postgres:17.11-alpine3.24")
    }
}
