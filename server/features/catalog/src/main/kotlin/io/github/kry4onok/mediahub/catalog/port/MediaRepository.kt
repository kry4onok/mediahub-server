package io.github.kry4onok.mediahub.catalog.port

import io.github.kry4onok.mediahub.catalog.domain.MediaItem
import io.github.kry4onok.mediahub.catalog.domain.MediaProvider
import io.github.kry4onok.mediahub.catalog.domain.MediaType
import java.util.UUID

interface MediaRepository {
    suspend fun findById(id: UUID): MediaItem?

    suspend fun findByExternalReference(
        provider: MediaProvider,
        externalId: String,
    ): MediaItem?

    suspend fun create(item: MediaItem): MediaItem

    suspend fun search(
        type: MediaType?,
        query: String?,
        limit: Int,
        offset: Int,
    ): List<MediaItem>
}

class MediaExternalReferenceConflictException(
    cause: Throwable? = null,
) : RuntimeException("Media external reference already exists", cause)
