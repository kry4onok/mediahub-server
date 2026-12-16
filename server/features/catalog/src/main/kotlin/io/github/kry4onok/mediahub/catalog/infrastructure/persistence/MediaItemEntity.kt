package io.github.kry4onok.mediahub.catalog.infrastructure.persistence

import io.github.kry4onok.mediahub.catalog.domain.MediaItem
import io.github.kry4onok.mediahub.catalog.domain.MediaProvider
import io.github.kry4onok.mediahub.catalog.domain.MediaType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

@Entity(name = "MediaItemEntity")
@Table(name = "media_items", schema = "catalog")
internal class MediaItemEntity(
    @field:Id
    @field:Column(name = "id", nullable = false, updatable = false)
    var id: UUID,
    @field:Enumerated(EnumType.STRING)
    @field:Column(name = "provider", nullable = false, length = 20)
    var provider: MediaProvider,
    @field:Column(name = "external_id", nullable = false, length = 100)
    var externalId: String,
    @field:Enumerated(EnumType.STRING)
    @field:Column(name = "media_type", nullable = false, length = 20)
    var type: MediaType,
    @field:Column(name = "title", nullable = false, length = 200)
    var title: String,
    @field:Column(name = "total_units", nullable = false)
    var totalUnits: Int,
    @field:Column(name = "external_rating")
    var externalRating: Double?,
    @field:Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: Instant,
) {
    fun toDomain(): MediaItem =
        MediaItem(
            id = id,
            provider = provider,
            externalId = externalId,
            type = type,
            title = title,
            totalUnits = totalUnits,
            externalRating = externalRating,
            createdAt = createdAt,
        )

    companion object {
        fun fromDomain(item: MediaItem): MediaItemEntity =
            MediaItemEntity(
                id = item.id,
                provider = item.provider,
                externalId = item.externalId,
                type = item.type,
                title = item.title,
                totalUnits = item.totalUnits,
                externalRating = item.externalRating,
                createdAt = item.createdAt,
            )
    }
}
