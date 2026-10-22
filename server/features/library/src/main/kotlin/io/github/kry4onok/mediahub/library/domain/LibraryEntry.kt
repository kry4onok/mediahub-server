package io.github.kry4onok.mediahub.library.domain

import java.time.Instant
import java.util.UUID

data class LibraryEntry(
    val id: UUID,
    val userId: UUID,
    val mediaId: UUID,
    val status: LibraryStatus,
    val progress: Int,
    val rating: Int?,
    val version: Long,
    val createdAt: Instant,
    val updatedAt: Instant,
)

enum class LibraryStatus {
    PLANNED,
    IN_PROGRESS,
    ON_HOLD,
    COMPLETED,
    DROPPED,
}
