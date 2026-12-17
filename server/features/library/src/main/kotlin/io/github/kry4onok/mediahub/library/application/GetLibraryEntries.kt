package io.github.kry4onok.mediahub.library.application

import io.github.kry4onok.mediahub.library.application.error.InvalidLibraryEntryException
import io.github.kry4onok.mediahub.library.application.error.LibraryEntryNotFoundException
import io.github.kry4onok.mediahub.library.domain.LibraryEntry
import io.github.kry4onok.mediahub.library.domain.LibraryStatus
import io.github.kry4onok.mediahub.library.port.LibraryRepository
import java.util.UUID

class GetLibraryEntries(
    private val libraryRepository: LibraryRepository,
) {
    suspend fun getById(
        userId: UUID,
        entryId: UUID,
    ): LibraryEntry = libraryRepository.findByIdForUser(entryId, userId) ?: throw LibraryEntryNotFoundException()

    suspend fun getByMedia(
        userId: UUID,
        mediaId: UUID,
    ): LibraryEntry = libraryRepository.findByUserAndMedia(userId, mediaId) ?: throw LibraryEntryNotFoundException()

    suspend fun get(
        userId: UUID,
        status: LibraryStatus?,
        minimumRating: Int?,
        limit: Int,
        offset: Int,
    ): List<LibraryEntry> {
        if (minimumRating != null && minimumRating !in 1..10) {
            throw InvalidLibraryEntryException("Minimum rating must be between 1 and 10")
        }
        if (limit !in 1..100) {
            throw InvalidLibraryEntryException("Limit must be between 1 and 100")
        }
        if (offset < 0) {
            throw InvalidLibraryEntryException("Offset must not be negative")
        }

        return libraryRepository.findAllForUser(
            userId = userId,
            status = status,
            minimumRating = minimumRating,
            limit = limit,
            offset = offset,
        )
    }
}
