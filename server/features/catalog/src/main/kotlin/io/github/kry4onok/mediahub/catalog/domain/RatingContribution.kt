package io.github.kry4onok.mediahub.catalog.domain

import java.util.UUID

data class RatingContribution(
    val entryId: UUID,
    val mediaId: UUID,
    val version: Long,
    val rating: Int?,
    val deleted: Boolean,
) {
    init {
        require(version >= 0) { "Version must not be negative" }
        require(rating == null || rating in 1..10) { "Rating must be between 1 and 10" }
    }
}
