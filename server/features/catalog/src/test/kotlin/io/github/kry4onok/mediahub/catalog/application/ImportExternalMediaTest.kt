package io.github.kry4onok.mediahub.catalog.application

import io.github.kry4onok.mediahub.catalog.application.error.InvalidMediaItemException
import io.github.kry4onok.mediahub.catalog.domain.MediaItem
import io.github.kry4onok.mediahub.catalog.domain.MediaProvider
import io.github.kry4onok.mediahub.catalog.domain.MediaType
import io.github.kry4onok.mediahub.catalog.port.ExternalCatalog
import io.github.kry4onok.mediahub.catalog.port.ExternalCatalogFailure
import io.github.kry4onok.mediahub.catalog.port.ExternalMedia
import io.github.kry4onok.mediahub.catalog.port.MediaRepository
import kotlinx.coroutines.runBlocking
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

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

    private class Records(
        initial: List<MediaItem> = emptyList(),
    ) : MediaRepository {
        val items = initial.toMutableList()

        override suspend fun findById(id: UUID) = items.find { it.id == id }

        override suspend fun findByExternalReference(
            provider: MediaProvider,
            externalId: String,
        ) = items.find { it.provider == provider && it.externalId == externalId }

        override suspend fun create(item: MediaItem) = item.also { items.add(it) }

        override suspend fun search(
            type: MediaType?,
            query: String?,
            limit: Int,
            offset: Int,
        ) = items.toList()
    }

    private fun record(
        provider: MediaProvider,
        reference: String,
        type: MediaType,
    ) = MediaItem(UUID.randomUUID(), provider, reference, type, "Existing", 1, null, java.time.Instant.now())

    @Test fun `cached references cannot bypass provider type and identity validation`() =
        runBlocking {
            val invalid =
                listOf(
                    Triple(MediaProvider.ANILIST, "1", MediaType.MOVIE),
                    Triple(MediaProvider.ANILIST, "bad", MediaType.ANIME),
                    Triple(MediaProvider.ANILIST, "0", MediaType.ANIME),
                    Triple(MediaProvider.TMDB, "movie:1", MediaType.ANIME),
                    Triple(MediaProvider.TMDB, "tv:1", MediaType.MOVIE),
                    Triple(MediaProvider.TMDB, "bad", MediaType.MOVIE),
                )
            for ((provider, id, type) in invalid) {
                val repository = Records(listOf(record(provider, id, type)))
                assertFailsWith<InvalidMediaItemException> {
                    ImportExternalMedia(repository, emptyMap()).importMedia(provider, id, type)
                }
                assertEquals(1, repository.items.size)
            }
        }

    @Test fun `a different upstream identity is never persisted`() =
        runBlocking {
            for ((provider, id, type) in listOf(
                Triple(MediaProvider.ANILIST, "1", MediaType.ANIME),
                Triple(MediaProvider.TMDB, "movie:1", MediaType.MOVIE),
                Triple(MediaProvider.TMDB, "tv:1", MediaType.SERIES),
            )) {
                val repository = Records()
                val source =
                    object : ExternalCatalog {
                        override suspend fun search(
                            query: String,
                            type: MediaType,
                        ) = emptyList<ExternalMedia>()

                        override suspend fun fetch(
                            externalId: String,
                            type: MediaType,
                        ) = ExternalMedia(provider.name, id.replace("1", "2"), type, "Different title", 1, null)
                    }
                assertFailsWith<ExternalCatalogFailure> {
                    ImportExternalMedia(repository, mapOf(provider to source)).importMedia(provider, id, type)
                }
                assertTrue(repository.items.isEmpty())
            }
        }

    @Test fun `bare TMDB requests use one canonical fetch and repeated import reuses it`() =
        runBlocking {
            val repository = Records()
            val requested = mutableListOf<String>()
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
                        requested += externalId
                        return ExternalMedia("TMDB", "movie:550", type, "Fight Club", 1, 8.4)
                    }
                }
            val service = ImportExternalMedia(repository, mapOf(MediaProvider.TMDB to source))
            val first = service.importMedia(MediaProvider.TMDB, "550", MediaType.MOVIE)
            val second = service.importMedia(MediaProvider.TMDB, "550", MediaType.MOVIE)
            assertEquals(first.id, second.id)
            assertEquals("movie:550", first.externalId)
            assertEquals(listOf("movie:550"), requested)
        }

    @Test fun `legacy bare TMDB reference of another type does not shadow a movie`() =
        runBlocking {
            val legacy = record(MediaProvider.TMDB, "550", MediaType.SERIES)
            val repository = Records(listOf(legacy))
            val source =
                object : ExternalCatalog {
                    override suspend fun search(
                        query: String,
                        type: MediaType,
                    ) = emptyList<ExternalMedia>()

                    override suspend fun fetch(
                        externalId: String,
                        type: MediaType,
                    ) = ExternalMedia("TMDB", externalId, type, "Fight Club", 1, null)
                }
            val imported =
                ImportExternalMedia(repository, mapOf(MediaProvider.TMDB to source))
                    .importMedia(MediaProvider.TMDB, "550", MediaType.MOVIE)
            assertEquals("movie:550", imported.externalId)
            assertTrue(imported.id != legacy.id)
            assertEquals(2, repository.items.size)
        }
}
