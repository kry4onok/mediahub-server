package io.github.kry4onok.mediahub.library.infrastructure.persistence

import io.github.kry4onok.mediahub.library.domain.LibraryEntry
import io.github.kry4onok.mediahub.library.domain.LibraryStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.Version
import java.time.Instant
import java.util.UUID

@Entity(name = "LibraryEntryEntity")
@Table(name = "library_items", schema = "library")
internal class LibraryEntryEntity(
    @field:Id
    @field:Column(name = "id", nullable = false, updatable = false)
    var id: UUID,
    @field:Column(name = "user_id", nullable = false, updatable = false)
    var userId: UUID,
    @field:Column(name = "media_id", nullable = false, updatable = false)
    var mediaId: UUID,
    @field:Enumerated(EnumType.STRING)
    @field:Column(name = "status", nullable = false, length = 20)
    var status: LibraryStatus,
    @field:Column(name = "progress", nullable = false)
    var progress: Int,
    @field:Column(name = "rating")
    var rating: Int?,
    @field:Version
    @field:Column(name = "version", nullable = false)
    var version: Long,
    @field:Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: Instant,
    @field:Column(name = "updated_at", nullable = false)
    var updatedAt: Instant,
) {
    fun toDomain(): LibraryEntry =
        LibraryEntry(
            id = id,
            userId = userId,
            mediaId = mediaId,
            status = status,
            progress = progress,
            rating = rating,
            version = version,
            createdAt = createdAt,
            updatedAt = updatedAt,
        )

    companion object {
        fun fromDomain(entry: LibraryEntry): LibraryEntryEntity =
            LibraryEntryEntity(
                id = entry.id,
                userId = entry.userId,
                mediaId = entry.mediaId,
                status = entry.status,
                progress = entry.progress,
                rating = entry.rating,
                version = entry.version,
                createdAt = entry.createdAt,
                updatedAt = entry.updatedAt,
            )
    }
}
