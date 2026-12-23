package io.github.kry4onok.mediahub.catalog.application

import io.github.kry4onok.mediahub.catalog.application.error.InvalidMediaItemException
import io.github.kry4onok.mediahub.catalog.domain.MediaItem
import io.github.kry4onok.mediahub.catalog.domain.MediaProvider
import io.github.kry4onok.mediahub.catalog.domain.MediaType
import io.github.kry4onok.mediahub.catalog.port.ExternalCatalog
import io.github.kry4onok.mediahub.catalog.port.ExternalMedia
import io.github.kry4onok.mediahub.catalog.port.MediaRepository
import kotlinx.coroutines.runBlocking
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ImportExternalMediaTest {
    @Test fun `canonical TMDB import reuses existing legacy reference without duplicating media`() =
        runBlocking {
            val existing =
                MediaItem(UUID.randomUUID(), MediaProvider.TMDB, "550", MediaType.MOVIE, "Fight Club", 1, null, java.time.Instant.now())
            val repository =
                object : MediaRepository {
                    override suspend fun findById(id: UUID) = existing.takeIf { it.id == id }

                    override suspend fun findByExternalReference(
                        provider: MediaProvider,
                        externalId: String,
                    ) = existing.takeIf { it.provider == provider && it.externalId == externalId }

                    override suspend fun create(item: MediaItem): MediaItem = error("Must reuse legacy reference")

                    override suspend fun search(
                        type: MediaType?,
                        query: String?,
                        limit: Int,
                        offset: Int,
                    ) = listOf(existing)
                }
            val source =
                object : ExternalCatalog {
                    override suspend fun search(
                        query: String,
                        type: MediaType,
                    ) = emptyList<ExternalMedia>()

                    override suspend fun fetch(
                        externalId: String,
                        type: MediaType,
                    ): ExternalMedia = error("Existing reference needs no network")
                }
            val result =
                ImportExternalMedia(
                    repository,
                    mapOf(MediaProvider.TMDB to source),
                ).importMedia(MediaProvider.TMDB, "movie:550", MediaType.MOVIE)
            assertEquals(existing.id, result.id)
        }

    @Test fun `imports real metadata once and rejects unknown episode count`() =
        runBlocking {
            val records = mutableListOf<MediaItem>()
            val repository =
                object : MediaRepository {
                    override suspend fun findById(id: UUID) = records.find { it.id == id }

                    override suspend fun findByExternalReference(
                        provider: MediaProvider,
                        externalId: String,
                    ) = records.find { it.provider == provider && it.externalId == externalId }

                    override suspend fun create(item: MediaItem) = item.also { records.add(it) }

                    override suspend fun search(
                        type: MediaType?,
                        query: String?,
                        limit: Int,
                        offset: Int,
                    ) = records.toList()
                }
            var units: Int? = 26
            var fetches = 0
            val source =
                object : ExternalCatalog {
                    override suspend fun search(
                        query: String,
                        type: MediaType,
                    ) = emptyList<ExternalMedia>()

                    override suspend fun fetch(
                        externalId: String,
                        type: MediaType,
                    ): ExternalMedia {
                        fetches++
                        return ExternalMedia("ANILIST", externalId, type, "Cowboy Bebop", units, 8.6)
                    }
                }
            val service = ImportExternalMedia(repository, mapOf(MediaProvider.ANILIST to source))
            val first = service.importMedia(MediaProvider.ANILIST, "1", MediaType.ANIME)
            assertEquals(first.id, service.importMedia(MediaProvider.ANILIST, "1", MediaType.ANIME).id)
            assertEquals(1, fetches)
            assertEquals(1, records.size)
            units = null
            assertFailsWith<InvalidMediaItemException> { service.importMedia(MediaProvider.ANILIST, "2", MediaType.ANIME) }
            assertEquals(1, records.size)
        }
}
