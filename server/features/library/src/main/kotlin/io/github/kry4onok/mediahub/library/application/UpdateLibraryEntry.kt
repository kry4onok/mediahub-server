package io.github.kry4onok.mediahub.library.application

import io.github.kry4onok.mediahub.library.application.error.ConcurrentLibraryUpdateException
import io.github.kry4onok.mediahub.library.application.error.InvalidLibraryEntryException
import io.github.kry4onok.mediahub.library.application.error.LibraryEntryNotFoundException
import io.github.kry4onok.mediahub.library.application.error.LibraryMediaNotFoundException
import io.github.kry4onok.mediahub.library.domain.LibraryEntry
import io.github.kry4onok.mediahub.library.domain.LibraryStatus
import io.github.kry4onok.mediahub.library.port.LibraryConcurrentModificationException
import io.github.kry4onok.mediahub.library.port.LibraryRepository
import io.github.kry4onok.mediahub.library.port.MediaLookup
import java.time.Clock
import java.util.UUID

class UpdateLibraryEntry(
    private val libraryRepository: LibraryRepository,
    private val mediaLookup: MediaLookup,
    private val clock: Clock = Clock.systemUTC(),
) {
    suspend fun update(
        userId: UUID,
        entryId: UUID,
        status: LibraryStatus?,
        progress: Int?,
        rating: Int?,
        clearRating: Boolean,
        expectedVersion: Long,
    ): LibraryEntry {
        if (status == null && progress == null && rating == null && !clearRating) {
            throw InvalidLibraryEntryException("At least one field must be provided")
        }
        if (rating != null && clearRating) {
            throw InvalidLibraryEntryException("Rating and clearRating cannot be used together")
        }
        if (rating != null && rating !in 1..10) {
            throw InvalidLibraryEntryException("Rating must be between 1 and 10")
        }

        val current =
            libraryRepository.findByIdForUser(entryId, userId)
                ?: throw LibraryEntryNotFoundException()
        if (current.version != expectedVersion) {
            throw ConcurrentLibraryUpdateException()
        }
        val media =
            mediaLookup.findById(current.mediaId)
                ?: throw LibraryMediaNotFoundException()

        var updatedProgress = progress ?: current.progress
        var updatedStatus = status ?: current.status

        if (updatedProgress !in 0..media.totalUnits) {
            throw InvalidLibraryEntryException(
                "Progress must be between 0 and ${media.totalUnits}",
            )
        }

        when (status) {
            LibraryStatus.PLANNED -> {
                if (progress != null && progress != 0) {
                    throw InvalidLibraryEntryException("Planned media must have zero progress")
                }
                updatedProgress = 0
            }

            LibraryStatus.COMPLETED -> {
                if (progress != null && progress != media.totalUnits) {
                    throw InvalidLibraryEntryException(
                        "Completed media must have progress ${media.totalUnits}",
                    )
                }
                updatedProgress = media.totalUnits
            }

            else -> Unit
        }

        updatedStatus =
            when {
                updatedProgress == media.totalUnits -> LibraryStatus.COMPLETED
                updatedProgress > 0 && updatedStatus == LibraryStatus.PLANNED -> LibraryStatus.IN_PROGRESS
                updatedProgress < media.totalUnits && updatedStatus == LibraryStatus.COMPLETED -> LibraryStatus.IN_PROGRESS
                else -> updatedStatus
            }

        val updated =
            current.copy(
                status = updatedStatus,
                progress = updatedProgress,
                rating = if (clearRating) null else rating ?: current.rating,
                updatedAt = clock.instant(),
            )

        return try {
            libraryRepository.update(updated)
        } catch (_: LibraryConcurrentModificationException) {
            throw ConcurrentLibraryUpdateException()
        }
    }
}
