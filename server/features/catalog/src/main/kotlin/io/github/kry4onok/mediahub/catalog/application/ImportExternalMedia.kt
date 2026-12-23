package io.github.kry4onok.mediahub.catalog.application

import io.github.kry4onok.mediahub.catalog.application.error.InvalidMediaItemException
import io.github.kry4onok.mediahub.catalog.application.error.MediaAlreadyExistsException
import io.github.kry4onok.mediahub.catalog.domain.MediaItem
import io.github.kry4onok.mediahub.catalog.domain.MediaProvider
import io.github.kry4onok.mediahub.catalog.domain.MediaType
import io.github.kry4onok.mediahub.catalog.port.ExternalCatalog
import io.github.kry4onok.mediahub.catalog.port.ExternalCatalogFailure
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
    ) = source(provider).search(query, type)

    suspend fun importMedia(
        provider: MediaProvider,
        id: String,
        type: MediaType,
    ): MediaItem {
        fun MediaItem.checked(): MediaItem {
            if (this.type != type) throw InvalidMediaItemException("Media type does not match")
            return this
        }
        existing(provider, id, type)?.let { return it.checked() }
        val external = source(provider).fetch(id, type)
        if (external.type != type || external.provider != provider.name) throw InvalidMediaItemException("Media provider or type mismatch")
        val units = external.totalUnits ?: throw InvalidMediaItemException("The provider has no confirmed episode count yet")
        existing(provider, external.externalId, type)?.let { return it.checked() }
        return try {
            CreateMediaItem(repository).create(provider, external.externalId, type, external.title, units, external.externalRating)
        } catch (conflict: MediaAlreadyExistsException) {
            repository.findByExternalReference(provider, external.externalId)?.checked() ?: throw conflict
        }
    }

    private suspend fun existing(
        provider: MediaProvider,
        id: String,
        type: MediaType,
    ): MediaItem? {
        repository.findByExternalReference(provider, id)?.let { return it }
        val prefix =
            when (type) {
                MediaType.MOVIE -> "movie:"
                MediaType.SERIES -> "tv:"
                else -> return null
            }
        if (provider != MediaProvider.TMDB || !id.startsWith(prefix)) return null
        val legacy = id.removePrefix(prefix)
        if (legacy.toIntOrNull()?.let { it > 0 } != true) return null
        return repository.findByExternalReference(provider, legacy)?.takeIf { it.type == type }
    }
}
