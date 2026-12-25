package io.github.kry4onok.mediahub.catalog.application

import io.github.kry4onok.mediahub.catalog.application.error.InvalidMediaItemException
import io.github.kry4onok.mediahub.catalog.application.error.MediaAlreadyExistsException
import io.github.kry4onok.mediahub.catalog.domain.MediaItem
import io.github.kry4onok.mediahub.catalog.domain.MediaProvider
import io.github.kry4onok.mediahub.catalog.domain.MediaType
import io.github.kry4onok.mediahub.catalog.port.ExternalCatalog
import io.github.kry4onok.mediahub.catalog.port.ExternalCatalogFailure
import io.github.kry4onok.mediahub.catalog.port.ExternalMedia
import io.github.kry4onok.mediahub.catalog.port.MediaRepository

class ImportExternalMedia(
    private val repository: MediaRepository,
    private val providers: Map<MediaProvider, ExternalCatalog>,
) {
    private fun source(provider: MediaProvider) = providers[provider] ?: throw ExternalCatalogFailure("provider_not_configured")

    suspend fun search(
        provider: MediaProvider,
        query: String,
        type: MediaType,
    ): List<ExternalMedia> {
        ExternalMediaReference.validateType(provider, type)
        return source(provider).search(query, type)
    }

    suspend fun importMedia(
        provider: MediaProvider,
        id: String,
        type: MediaType,
    ): MediaItem {
        fun MediaItem.checked(): MediaItem {
            if (this.type != type) throw InvalidMediaItemException("Media type does not match")
            return this
        }
        val reference = ExternalMediaReference.parse(provider, id, type)
        existing(provider, reference, type)?.let { return it.checked() }
        val external = source(provider).fetch(reference.id, type)
        if (external.type != type || external.provider != provider.name) throw ExternalCatalogFailure("provider_unavailable")
        val returned =
            try {
                ExternalMediaReference.parse(provider, external.externalId, type)
            } catch (_: InvalidMediaItemException) {
                throw ExternalCatalogFailure("provider_unavailable")
            }
        if (returned.id != reference.id) throw ExternalCatalogFailure("provider_unavailable")
        val units = external.totalUnits ?: throw InvalidMediaItemException("The provider has no confirmed episode count yet")
        existing(provider, reference, type)?.let { return it.checked() }
        return try {
            CreateMediaItem(repository).create(provider, reference.id, type, external.title, units, external.externalRating)
        } catch (conflict: MediaAlreadyExistsException) {
            repository.findByExternalReference(provider, reference.id)?.checked() ?: throw conflict
        }
    }

    private suspend fun existing(
        provider: MediaProvider,
        reference: ExternalMediaReference,
        type: MediaType,
    ): MediaItem? {
        repository.findByExternalReference(provider, reference.id)?.let { return it }
        return reference.legacyId?.let { legacy ->
            repository.findByExternalReference(provider, legacy)?.takeIf { it.type == type }
        }
    }
}
