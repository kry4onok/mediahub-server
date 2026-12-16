package io.github.kry4onok.mediahub.catalog.application

import io.github.kry4onok.mediahub.catalog.application.error.InvalidMediaItemException
import io.github.kry4onok.mediahub.catalog.application.error.MediaAlreadyExistsException
import io.github.kry4onok.mediahub.catalog.domain.MediaItem
import io.github.kry4onok.mediahub.catalog.domain.MediaProvider
import io.github.kry4onok.mediahub.catalog.domain.MediaType
import io.github.kry4onok.mediahub.catalog.port.MediaExternalReferenceConflictException
import io.github.kry4onok.mediahub.catalog.port.MediaRepository
import java.time.Clock
import java.util.UUID

class CreateMediaItem(
    private val mediaRepository: MediaRepository,
    private val clock: Clock = Clock.systemUTC(),
    private val generateId: () -> UUID = UUID::randomUUID,
) {
    suspend fun create(
        provider: MediaProvider,
        externalId: String,
        type: MediaType,
        title: String,
        totalUnits: Int,
        externalRating: Double?,
    ): MediaItem {
        val normalizedExternalId = externalId.trim()
        val normalizedTitle = title.trim()

        if (normalizedExternalId.isEmpty() || normalizedExternalId.length > 100) {
            throw InvalidMediaItemException("External id must contain between 1 and 100 characters")
        }
        if (normalizedTitle.isEmpty() || normalizedTitle.length > 200) {
            throw InvalidMediaItemException("Title must contain between 1 and 200 characters")
        }
        if (totalUnits < 1) {
            throw InvalidMediaItemException("Total units must be at least 1")
        }
        if (type == MediaType.MOVIE && totalUnits != 1) {
            throw InvalidMediaItemException("A movie must have exactly one progress unit")
        }
        if (externalRating != null && externalRating !in 0.0..10.0) {
            throw InvalidMediaItemException("External rating must be between 0 and 10")
        }
        if (mediaRepository.findByExternalReference(provider, normalizedExternalId) != null) {
            throw MediaAlreadyExistsException()
        }

        val item =
            MediaItem(
                id = generateId(),
                provider = provider,
                externalId = normalizedExternalId,
                type = type,
                title = normalizedTitle,
                totalUnits = totalUnits,
                externalRating = externalRating,
                createdAt = clock.instant(),
            )

        return try {
            mediaRepository.create(item)
        } catch (_: MediaExternalReferenceConflictException) {
            throw MediaAlreadyExistsException()
        }
    }
}
