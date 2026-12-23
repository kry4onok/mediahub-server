package io.github.kry4onok.mediahub.catalog.port

import io.github.kry4onok.mediahub.catalog.domain.MediaType
import kotlinx.serialization.Serializable

@Serializable
data class ExternalMedia(
    val provider: String,
    val externalId: String,
    val type: MediaType,
    val title: String,
    val totalUnits: Int?,
    val externalRating: Double?,
)

interface ExternalCatalog {
    suspend fun search(
        query: String,
        type: MediaType,
    ): List<ExternalMedia>

    suspend fun fetch(
        externalId: String,
        type: MediaType,
    ): ExternalMedia
}

class ExternalCatalogFailure(
    val code: String,
) : RuntimeException(
        when (code) {
            "provider_not_configured" -> "External provider is not configured"
            "provider_timeout" -> "External provider timed out"
            "provider_not_found" -> "External media was not found"
            else -> "External provider is temporarily unavailable"
        },
    )
