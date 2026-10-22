package io.github.kry4onok.mediahub.library.application

import io.github.kry4onok.mediahub.library.application.error.LibraryEntryNotFoundException
import io.github.kry4onok.mediahub.library.port.LibraryRepository
import java.util.UUID

class DeleteLibraryEntry(
    private val libraryRepository: LibraryRepository,
) {
    suspend fun delete(userId: UUID, entryId: UUID) {
        if (!libraryRepository.delete(entryId, userId)) {
            throw LibraryEntryNotFoundException()
        }
    }
}
