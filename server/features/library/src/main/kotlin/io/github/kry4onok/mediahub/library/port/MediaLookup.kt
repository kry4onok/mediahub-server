package io.github.kry4onok.mediahub.library.port

import java.util.UUID

fun interface MediaLookup {
    suspend fun findById(mediaId: UUID): MediaDetails?
}

data class MediaDetails(
    val id: UUID,
    val totalUnits: Int,
)
