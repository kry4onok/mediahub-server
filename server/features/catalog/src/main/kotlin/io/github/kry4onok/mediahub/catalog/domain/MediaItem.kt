package io.github.kry4onok.mediahub.catalog.domain

import java.time.Instant
import java.util.UUID

data class MediaItem(
    val id: UUID,
    val provider: MediaProvider,
    val externalId: String,
    val type: MediaType,
    val title: String,
    val totalUnits: Int,
    val externalRating: Double?,
    val createdAt: Instant,
)

enum class MediaProvider {
    TMDB,
    ANILIST,
}

enum class MediaType {
    MOVIE,
    SERIES,
    ANIME,
}
