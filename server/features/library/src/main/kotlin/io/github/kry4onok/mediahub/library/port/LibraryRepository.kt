package io.github.kry4onok.mediahub.library.port

import io.github.kry4onok.mediahub.library.domain.LibraryEntry
import io.github.kry4onok.mediahub.library.domain.LibraryStatus
import java.util.UUID

interface LibraryRepository {
    suspend fun findByIdForUser(
        id: UUID,
        userId: UUID,
    ): LibraryEntry?

    suspend fun findByUserAndMedia(
        userId: UUID,
        mediaId: UUID,
    ): LibraryEntry?

    suspend fun findAllForUser(
        userId: UUID,
        status: LibraryStatus?,
        minimumRating: Int?,
        limit: Int,
        offset: Int,
    ): List<LibraryEntry>

    suspend fun create(entry: LibraryEntry): LibraryEntry

    suspend fun update(entry: LibraryEntry): LibraryEntry

    suspend fun delete(
        id: UUID,
        userId: UUID,
    ): Boolean
}

class LibraryEntryConflictException(
    cause: Throwable? = null,
) : RuntimeException("Media item is already present in the user library", cause)

class LibraryConcurrentModificationException(
    cause: Throwable? = null,
) : RuntimeException("Library entry was modified concurrently", cause)
