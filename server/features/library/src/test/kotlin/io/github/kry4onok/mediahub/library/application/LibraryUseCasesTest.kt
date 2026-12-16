package io.github.kry4onok.mediahub.library.application

import io.github.kry4onok.mediahub.library.application.error.ConcurrentLibraryUpdateException
import io.github.kry4onok.mediahub.library.application.error.InvalidLibraryEntryException
import io.github.kry4onok.mediahub.library.application.error.MediaAlreadyInLibraryException
import io.github.kry4onok.mediahub.library.domain.LibraryEntry
import io.github.kry4onok.mediahub.library.domain.LibraryStatus
import io.github.kry4onok.mediahub.library.port.LibraryConcurrentModificationException
import io.github.kry4onok.mediahub.library.port.LibraryRepository
import io.github.kry4onok.mediahub.library.port.MediaDetails
import io.github.kry4onok.mediahub.library.port.MediaLookup
import io.github.kry4onok.mediahub.library.port.UserLookup
import kotlinx.coroutines.runBlocking
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LibraryUseCasesTest {
    @Test
    fun `add creates planned entry with zero progress`(): Unit =
        runBlocking {
            val repository = FakeLibraryRepository()
            val useCase = AddLibraryEntry(repository, MEDIA_LOOKUP, UserLookup { true }, FIXED_CLOCK) { ENTRY_ID }

            val entry = useCase.add(USER_ID, MEDIA_ID)

            assertEquals(LibraryStatus.PLANNED, entry.status)
            assertEquals(0, entry.progress)
            assertEquals(null, entry.rating)
            assertEquals(FIXED_INSTANT, entry.createdAt)
            assertEquals(listOf(entry), repository.entries)
        }

    @Test
    fun `same media cannot be added to one user twice`(): Unit =
        runBlocking {
            val repository = FakeLibraryRepository(mutableListOf(entry()))
            val useCase = AddLibraryEntry(repository, MEDIA_LOOKUP, UserLookup { true })

            assertFailsWith<MediaAlreadyInLibraryException> {
                useCase.add(USER_ID, MEDIA_ID)
            }
        }

    @Test
    fun `positive progress changes planned entry to in progress`(): Unit =
        runBlocking {
            val repository = FakeLibraryRepository(mutableListOf(entry()))
            val useCase = UpdateLibraryEntry(repository, MEDIA_LOOKUP, FIXED_CLOCK)

            val updated =
                useCase.update(
                    userId = USER_ID,
                    entryId = ENTRY_ID,
                    status = null,
                    progress = 3,
                    rating = null,
                    clearRating = false,
                    expectedVersion = 0,
                )

            assertEquals(LibraryStatus.IN_PROGRESS, updated.status)
            assertEquals(3, updated.progress)
            assertEquals(1, updated.version)
        }

    @Test
    fun `full progress marks entry completed`(): Unit =
        runBlocking {
            val repository = FakeLibraryRepository(mutableListOf(entry()))
            val updated =
                UpdateLibraryEntry(repository, MEDIA_LOOKUP, FIXED_CLOCK).update(
                    USER_ID,
                    ENTRY_ID,
                    status = null,
                    progress = 12,
                    rating = 9,
                    clearRating = false,
                    expectedVersion = 0,
                )

            assertEquals(LibraryStatus.COMPLETED, updated.status)
            assertEquals(12, updated.progress)
            assertEquals(9, updated.rating)
        }

    @Test
    fun `progress cannot exceed media units`(): Unit =
        runBlocking {
            val repository = FakeLibraryRepository(mutableListOf(entry()))

            assertFailsWith<InvalidLibraryEntryException> {
                UpdateLibraryEntry(repository, MEDIA_LOOKUP).update(
                    USER_ID,
                    ENTRY_ID,
                    status = null,
                    progress = 13,
                    rating = null,
                    clearRating = false,
                    expectedVersion = 0,
                )
            }
        }

    @Test
    fun `stale version rejects concurrent update`(): Unit =
        runBlocking {
            val repository = FakeLibraryRepository(mutableListOf(entry().copy(version = 2)))

            assertFailsWith<ConcurrentLibraryUpdateException> {
                UpdateLibraryEntry(repository, MEDIA_LOOKUP).update(
                    USER_ID,
                    ENTRY_ID,
                    status = LibraryStatus.ON_HOLD,
                    progress = null,
                    rating = null,
                    clearRating = false,
                    expectedVersion = 1,
                )
            }
        }

    @Test
    fun `delete conflict is reported as a business concurrency error`(): Unit =
        runBlocking {
            val repository =
                object : LibraryRepository by FakeLibraryRepository() {
                    override suspend fun delete(
                        id: UUID,
                        userId: UUID,
                    ): Boolean = throw LibraryConcurrentModificationException()
                }
            assertFailsWith<ConcurrentLibraryUpdateException> { DeleteLibraryEntry(repository).delete(USER_ID, ENTRY_ID) }
        }

    private companion object {
        val USER_ID: UUID = UUID.fromString("c7cd3e2f-5fa5-41eb-aa9a-d5fcc695a8d1")
        val MEDIA_ID: UUID = UUID.fromString("91376495-8153-43ee-8b76-624f7cc25ba9")
        val ENTRY_ID: UUID = UUID.fromString("73aa1095-8a04-4484-990d-ff9ebdcab125")
        val FIXED_INSTANT: Instant = Instant.parse("2026-10-20T12:00:00Z")
        val FIXED_CLOCK: Clock = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC)
        val MEDIA_LOOKUP =
            MediaLookup { mediaId ->
                if (mediaId == MEDIA_ID) MediaDetails(MEDIA_ID, 12) else null
            }

        fun entry() =
            LibraryEntry(
                id = ENTRY_ID,
                userId = USER_ID,
                mediaId = MEDIA_ID,
                status = LibraryStatus.PLANNED,
                progress = 0,
                rating = null,
                version = 0,
                createdAt = FIXED_INSTANT,
                updatedAt = FIXED_INSTANT,
            )
    }
}

internal class FakeLibraryRepository(
    val entries: MutableList<LibraryEntry> = mutableListOf(),
) : LibraryRepository {
    override suspend fun findByIdForUser(
        id: UUID,
        userId: UUID,
    ): LibraryEntry? = entries.find { it.id == id && it.userId == userId }

    override suspend fun findByUserAndMedia(
        userId: UUID,
        mediaId: UUID,
    ): LibraryEntry? = entries.find { it.userId == userId && it.mediaId == mediaId }

    override suspend fun findAllForUser(
        userId: UUID,
        status: LibraryStatus?,
        minimumRating: Int?,
        limit: Int,
        offset: Int,
    ): List<LibraryEntry> =
        entries
            .filter { it.userId == userId }
            .filter { status == null || it.status == status }
            .filter { minimumRating == null || (it.rating ?: 0) >= minimumRating }
            .drop(offset)
            .take(limit)

    override suspend fun create(entry: LibraryEntry): LibraryEntry {
        entries += entry
        return entry
    }

    override suspend fun update(entry: LibraryEntry): LibraryEntry {
        val index = entries.indexOfFirst { it.id == entry.id }
        val persisted = entry.copy(version = entry.version + 1)
        entries[index] = persisted
        return persisted
    }

    override suspend fun delete(
        id: UUID,
        userId: UUID,
    ): Boolean = entries.removeIf { it.id == id && it.userId == userId }
}
