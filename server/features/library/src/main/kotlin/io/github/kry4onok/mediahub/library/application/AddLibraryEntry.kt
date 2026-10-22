package io.github.kry4onok.mediahub.library.application

import io.github.kry4onok.mediahub.library.application.error.LibraryMediaNotFoundException
import io.github.kry4onok.mediahub.library.application.error.MediaAlreadyInLibraryException
import io.github.kry4onok.mediahub.library.domain.LibraryEntry
import io.github.kry4onok.mediahub.library.domain.LibraryStatus
import io.github.kry4onok.mediahub.library.port.LibraryEntryConflictException
import io.github.kry4onok.mediahub.library.port.LibraryRepository
import io.github.kry4onok.mediahub.library.port.MediaLookup
import java.time.Clock
import java.util.UUID

class AddLibraryEntry(
    private val libraryRepository: LibraryRepository,
    private val mediaLookup: MediaLookup,
    private val clock: Clock = Clock.systemUTC(),
    private val generateId: () -> UUID = UUID::randomUUID,
) {
    suspend fun add(userId: UUID, mediaId: UUID): LibraryEntry {
        mediaLookup.findById(mediaId) ?: throw LibraryMediaNotFoundException()
        if (libraryRepository.findByUserAndMedia(userId, mediaId) != null) {
            throw MediaAlreadyInLibraryException()
        }

        val now = clock.instant()
        val entry = LibraryEntry(
            id = generateId(),
            userId = userId,
            mediaId = mediaId,
            status = LibraryStatus.PLANNED,
            progress = 0,
            rating = null,
            version = 0,
            createdAt = now,
            updatedAt = now,
        )

        return try {
            libraryRepository.create(entry)
        } catch (_: LibraryEntryConflictException) {
            throw MediaAlreadyInLibraryException()
        }
    }
}
