package io.github.kry4onok.mediahub.catalog.application

import io.github.kry4onok.mediahub.catalog.application.error.MediaNotFoundException
import io.github.kry4onok.mediahub.catalog.domain.MediaItem
import io.github.kry4onok.mediahub.catalog.port.MediaRepository
import java.util.UUID

class GetMediaItem(
    private val mediaRepository: MediaRepository,
) {
    suspend fun get(id: UUID): MediaItem =
        mediaRepository.findById(id) ?: throw MediaNotFoundException()
}
