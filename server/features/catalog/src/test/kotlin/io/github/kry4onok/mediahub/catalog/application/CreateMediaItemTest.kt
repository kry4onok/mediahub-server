package io.github.kry4onok.mediahub.catalog.application

import io.github.kry4onok.mediahub.catalog.application.error.InvalidMediaItemException
import io.github.kry4onok.mediahub.catalog.application.error.MediaAlreadyExistsException
import io.github.kry4onok.mediahub.catalog.domain.MediaItem
import io.github.kry4onok.mediahub.catalog.domain.MediaProvider
import io.github.kry4onok.mediahub.catalog.domain.MediaType
import io.github.kry4onok.mediahub.catalog.port.MediaRepository
import kotlinx.coroutines.runBlocking
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CreateMediaItemTest {
    @Test
    fun `create normalizes values and persists media`(): Unit =
        runBlocking {
            val repository = FakeMediaRepository()
            val useCase = CreateMediaItem(repository, FIXED_CLOCK) { MEDIA_ID }

            val media =
                useCase.create(
                    provider = MediaProvider.TMDB,
                    externalId = " 550 ",
                    type = MediaType.MOVIE,
                    title = " Fight Club ",
                    totalUnits = 1,
                    externalRating = 8.4,
                )

            assertEquals(MEDIA_ID, media.id)
            assertEquals("550", media.externalId)
            assertEquals("Fight Club", media.title)
            assertEquals(FIXED_INSTANT, media.createdAt)
            assertEquals(listOf(media), repository.created)
        }

    @Test
    fun `movie must have exactly one progress unit`(): Unit =
        runBlocking {
            val repository = FakeMediaRepository()
            val useCase = CreateMediaItem(repository)

            assertFailsWith<InvalidMediaItemException> {
                useCase.create(
                    MediaProvider.TMDB,
                    "550",
                    MediaType.MOVIE,
                    "Fight Club",
                    totalUnits = 2,
                    externalRating = null,
                )
            }
            assertEquals(emptyList(), repository.created)
        }

    @Test
    fun `same provider and external id cannot be created twice`(): Unit =
        runBlocking {
            val existing = mediaItem()
            val repository = FakeMediaRepository(mutableListOf(existing))
            val useCase = CreateMediaItem(repository)

            assertFailsWith<MediaAlreadyExistsException> {
                useCase.create(
                    existing.provider,
                    existing.externalId,
                    existing.type,
                    existing.title,
                    existing.totalUnits,
                    existing.externalRating,
                )
            }
        }

    private companion object {
        val MEDIA_ID: UUID = UUID.fromString("94e61717-c478-4ec6-a285-f985802c9eb6")
        val FIXED_INSTANT: Instant = Instant.parse("2026-10-20T12:00:00Z")
        val FIXED_CLOCK: Clock = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC)

        fun mediaItem() =
            MediaItem(
                id = MEDIA_ID,
                provider = MediaProvider.TMDB,
                externalId = "550",
                type = MediaType.MOVIE,
                title = "Fight Club",
                totalUnits = 1,
                externalRating = 8.4,
                createdAt = FIXED_INSTANT,
            )
    }
}

private class FakeMediaRepository(
    private val items: MutableList<MediaItem> = mutableListOf(),
) : MediaRepository {
    val created = mutableListOf<MediaItem>()

    override suspend fun findById(id: UUID): MediaItem? = items.find { it.id == id }

    override suspend fun findByExternalReference(
        provider: MediaProvider,
        externalId: String,
    ): MediaItem? = items.find { it.provider == provider && it.externalId == externalId }

    override suspend fun create(item: MediaItem): MediaItem {
        created += item
        items += item
        return item
    }

    override suspend fun search(
        type: MediaType?,
        query: String?,
        limit: Int,
        offset: Int,
    ): List<MediaItem> = items.drop(offset).take(limit)
}
