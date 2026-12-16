package io.github.kry4onok.mediahub.library.application

import io.github.kry4onok.mediahub.library.application.error.ConcurrentLibraryUpdateException
import io.github.kry4onok.mediahub.library.application.error.LibraryEntryNotFoundException
import io.github.kry4onok.mediahub.library.port.LibraryConcurrentModificationException
import io.github.kry4onok.mediahub.library.port.LibraryRepository
import java.util.UUID

class DeleteLibraryEntry(
    private val libraryRepository: LibraryRepository,
) {
    suspend fun delete(
        userId: UUID,
        entryId: UUID,
    ) {
        try {
            if (!libraryRepository.delete(entryId, userId)) throw LibraryEntryNotFoundException()
        } catch (_: LibraryConcurrentModificationException) {
            throw ConcurrentLibraryUpdateException()
        }
    }
}
