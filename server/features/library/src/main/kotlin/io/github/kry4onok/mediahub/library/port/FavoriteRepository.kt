package io.github.kry4onok.mediahub.library.port

import io.github.kry4onok.mediahub.library.domain.Favorite
import java.util.UUID

interface FavoriteRepository {
    suspend fun find(
        userId: UUID,
        mediaId: UUID,
    ): Favorite?

    suspend fun put(favorite: Favorite): Favorite

    suspend fun remove(
        userId: UUID,
        mediaId: UUID,
    )

    suspend fun list(
        userId: UUID,
        limit: Int,
        offset: Int,
    ): List<Favorite>
}
