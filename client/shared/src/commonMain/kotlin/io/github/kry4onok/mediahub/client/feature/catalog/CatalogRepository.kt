package io.github.kry4onok.mediahub.client.feature.catalog

import io.github.kry4onok.mediahub.client.core.network.MediaDto
import io.github.kry4onok.mediahub.client.core.session.SessionController
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class CatalogRepository(
    private val session: SessionController,
) {
    private val lease = session.lease()
    private val metadata = Semaphore(4)
    private val cache = linkedMapOf<String, MediaDto>()
    private var generation = 0L

    fun clearCache() {
        generation++
        cache.clear()
    }

    private fun remember(media: MediaDto) {
        cache[media.id] = media
        if (cache.size > 100) cache.remove(cache.keys.first())
    }

    suspend fun search(
        query: String,
        type: String?,
        offset: Int,
    ): List<MediaDto> =
        session.request(lease) {
            searchMedia(query, type, 20, offset)
        }

    suspend fun media(
        id: String,
        refresh: Boolean = false,
    ): MediaDto {
        if (!refresh) cache[id]?.let { return it }
        val current = generation
        return metadata.withPermit {
            val media = session.request(lease) { getMedia(id) }
            if (generation == current) remember(media)
            media
        }
    }
}
