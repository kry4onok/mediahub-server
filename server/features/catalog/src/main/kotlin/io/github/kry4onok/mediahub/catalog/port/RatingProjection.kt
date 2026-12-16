package io.github.kry4onok.mediahub.catalog.port

import io.github.kry4onok.mediahub.catalog.domain.RatingContribution

fun interface RatingProjection {
    suspend fun apply(contribution: RatingContribution)
}
