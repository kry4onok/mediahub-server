package io.github.kry4onok.mediahub.catalog.application

import io.github.kry4onok.mediahub.catalog.application.error.InvalidMediaItemException
import io.github.kry4onok.mediahub.catalog.domain.MediaItem
import io.github.kry4onok.mediahub.catalog.domain.MediaType
import io.github.kry4onok.mediahub.catalog.port.MediaRepository

class SearchMediaItems(
    private val mediaRepository: MediaRepository,
) {
    suspend fun search(
        type: MediaType?,
        query: String?,
        limit: Int,
        offset: Int,
    ): List<MediaItem> {
        if (limit !in 1..100) {
            throw InvalidMediaItemException("Limit must be between 1 and 100")
        }
        if (offset < 0) {
            throw InvalidMediaItemException("Offset must not be negative")
        }

        val normalizedQuery = query?.trim()?.takeIf { it.isNotEmpty() }
        return mediaRepository.search(type, normalizedQuery, limit, offset)
    }
}
