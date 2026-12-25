package io.github.kry4onok.mediahub.catalog.application

import io.github.kry4onok.mediahub.catalog.application.error.InvalidMediaItemException
import io.github.kry4onok.mediahub.catalog.domain.MediaProvider
import io.github.kry4onok.mediahub.catalog.domain.MediaType

data class ExternalMediaReference private constructor(
    val id: String,
    val legacyId: String? = null,
) {
    companion object {
        fun validateType(
            provider: MediaProvider,
            type: MediaType,
        ) {
            val supported =
                when (provider) {
                    MediaProvider.ANILIST -> type == MediaType.ANIME
                    MediaProvider.TMDB -> type == MediaType.MOVIE || type == MediaType.SERIES
                }
            if (!supported) throw InvalidMediaItemException("Unsupported external provider or media type")
        }

        fun parse(
            provider: MediaProvider,
            raw: String,
            type: MediaType,
        ): ExternalMediaReference {
            validateType(provider, type)
            val prefix =
                if (provider == MediaProvider.TMDB) {
                    if (type == MediaType.MOVIE) "movie:" else "tv:"
                } else {
                    ""
                }
            val numeric = if (prefix.isNotEmpty() && raw.startsWith(prefix)) raw.removePrefix(prefix) else raw
            if (!numeric.matches(Regex("[0-9]{1,10}"))) throw InvalidMediaItemException("Invalid external id")
            val id =
                numeric.toIntOrNull()?.takeIf { it > 0 }?.toString()
                    ?: throw InvalidMediaItemException("Invalid external id")
            return ExternalMediaReference(prefix + id, id.takeIf { provider == MediaProvider.TMDB })
        }
    }
}
