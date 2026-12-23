package io.github.kry4onok.mediahub.library.application

import io.github.kry4onok.mediahub.library.application.error.InvalidLibraryEntryException
import io.github.kry4onok.mediahub.library.application.error.LibraryMediaNotFoundException
import io.github.kry4onok.mediahub.library.application.error.LibraryUserNotFoundException
import io.github.kry4onok.mediahub.library.domain.Favorite
import io.github.kry4onok.mediahub.library.port.FavoriteRepository
import io.github.kry4onok.mediahub.library.port.MediaLookup
import io.github.kry4onok.mediahub.library.port.UserLookup
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.Clock
import java.util.UUID

class ManageFavorites(
    private val repository: FavoriteRepository,
    private val media: MediaLookup,
    private val users: UserLookup,
    private val clock: Clock = Clock.systemUTC(),
) {
    suspend fun find(
        userId: UUID,
        mediaId: UUID,
    ): Favorite? = repository.find(userId, mediaId)

    suspend fun list(
        userId: UUID,
        limit: Int,
        offset: Int,
    ): List<Favorite> {
        if (limit !in 1..100 || offset < 0) throw InvalidLibraryEntryException("Invalid favorites pagination")
        return repository.list(userId, limit, offset)
    }

    suspend fun set(
        userId: UUID,
        mediaId: UUID,
        selected: Boolean,
    ): Favorite? {
        if (!selected) {
            repository.remove(userId, mediaId)
            return null
        }
        coroutineScope {
            val user = async { users.exists(userId) }
            val item = async { media.findById(mediaId) }
            if (!user.await()) throw LibraryUserNotFoundException()
            item.await() ?: throw LibraryMediaNotFoundException()
        }
        return repository.put(Favorite(userId, mediaId, clock.instant()))
    }
}
