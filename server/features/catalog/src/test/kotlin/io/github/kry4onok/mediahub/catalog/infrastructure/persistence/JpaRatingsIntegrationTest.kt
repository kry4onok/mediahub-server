package io.github.kry4onok.mediahub.catalog.infrastructure.persistence

import io.github.kry4onok.mediahub.catalog.domain.MediaItem
import io.github.kry4onok.mediahub.catalog.domain.MediaProvider
import io.github.kry4onok.mediahub.catalog.domain.MediaType
import io.github.kry4onok.mediahub.catalog.domain.RatingContribution
import jakarta.persistence.Persistence
import kotlinx.coroutines.runBlocking
import org.flywaydb.core.Flyway
import org.postgresql.ds.PGSimpleDataSource
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

@Testcontainers
class JpaRatingsIntegrationTest {
    @Test
    fun `ratings converge across duplicate stale clear delete and readd events`(): Unit =
        runBlocking {
            withRepositories { media, ratings ->
                val item = media.create(item())
                val entryId = UUID.randomUUID()
                ratings.apply(RatingContribution(entryId, item.id, 2, 8, false))
                ratings.apply(RatingContribution(entryId, item.id, 1, 3, false))
                ratings.apply(RatingContribution(entryId, item.id, 2, 8, false))
                assertEquals(8.0, media.findById(item.id)?.communityRating)
                assertEquals(1L, media.findById(item.id)?.ratingsCount)
                ratings.apply(RatingContribution(UUID.randomUUID(), item.id, 0, 6, false))
                assertEquals(7.0, media.findById(item.id)?.communityRating)
                assertEquals(2L, media.findById(item.id)?.ratingsCount)
                ratings.apply(RatingContribution(entryId, item.id, 3, null, false))
                assertEquals(6.0, media.findById(item.id)?.communityRating)
                ratings.apply(RatingContribution(entryId, item.id, 4, 10, true))
                ratings.apply(RatingContribution(entryId, item.id, 2, 8, false))
                assertEquals(1L, media.findById(item.id)?.ratingsCount)
                ratings.apply(RatingContribution(UUID.randomUUID(), item.id, 0, 9, false))
                assertEquals(7.5, media.findById(item.id)?.communityRating)
                assertEquals(7.5, media.search(null, item.title, 20, 0).single().communityRating)
            }
        }

    @Test
    fun `entry cannot change its media reference`() =
        runBlocking {
            withRepositories { media, ratings ->
                val first = media.create(item())
                val second = media.create(item())
                val entryId = UUID.randomUUID()
                ratings.apply(RatingContribution(entryId, first.id, 0, 9, false))
                assertFailsWith<IllegalArgumentException> { ratings.apply(RatingContribution(entryId, second.id, 1, 5, false)) }
                assertEquals(9.0, media.findById(first.id)?.communityRating)
                assertNull(media.findById(second.id)?.communityRating)
            }
        }

    private suspend fun withRepositories(test: suspend (JpaMediaRepository, JpaRatingProjection) -> Unit) {
        Flyway
            .configure()
            .dataSource(postgres.jdbcUrl, postgres.username, postgres.password)
            .locations("classpath:db/migration/catalog")
            .load()
            .migrate()
        val source =
            PGSimpleDataSource().apply {
                setURL(postgres.jdbcUrl)
                user = postgres.username
                password = postgres.password
            }
        val factory = Persistence.createEntityManagerFactory("mediahub", mapOf("jakarta.persistence.nonJtaDataSource" to source))
        try {
            test(JpaMediaRepository(factory), JpaRatingProjection(factory))
        } finally {
            factory.close()
        }
    }

    private fun item() =
        MediaItem(
            UUID.randomUUID(),
            MediaProvider.TMDB,
            UUID.randomUUID().toString(),
            MediaType.MOVIE,
            UUID.randomUUID().toString(),
            1,
            null,
            Instant.parse("2026-12-16T12:00:00Z"),
        )

    private companion object {
        @Container
        @JvmStatic
        val postgres = PostgreSQLContainer(System.getenv("TEST_POSTGRES_IMAGE") ?: "postgres:17.11-alpine3.24")
    }
}
