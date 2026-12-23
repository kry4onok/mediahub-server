package io.github.kry4onok.mediahub.library.domain

import java.time.Instant
import java.util.UUID

data class Favorite(
    val userId: UUID,
    val mediaId: UUID,
    val createdAt: Instant,
)
