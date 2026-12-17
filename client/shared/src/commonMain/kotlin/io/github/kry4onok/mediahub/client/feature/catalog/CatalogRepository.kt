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

    suspend fun search(
        query: String,
        type: String?,
        offset: Int,
    ): List<MediaDto> =
        session.request(lease) {
            searchMedia(query, type, 20, offset)
        }

    suspend fun media(id: String): MediaDto = metadata.withPermit { session.request(lease) { getMedia(id) } }
}
