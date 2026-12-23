package io.github.kry4onok.mediahub.library.application

import io.github.kry4onok.mediahub.library.application.error.InvalidLibraryEntryException
import io.github.kry4onok.mediahub.library.application.error.LibraryMediaNotFoundException
import io.github.kry4onok.mediahub.library.application.error.LibraryUserNotFoundException
import io.github.kry4onok.mediahub.library.domain.Favorite
import io.github.kry4onok.mediahub.library.port.FavoriteRepository
import io.github.kry4onok.mediahub.library.port.MediaDetails
import io.github.kry4onok.mediahub.library.port.MediaLookup
import io.github.kry4onok.mediahub.library.port.UserLookup
import kotlinx.coroutines.runBlocking
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ManageFavoritesTest {
    private val user = UUID.randomUUID()
    private val another = UUID.randomUUID()
    private val mediaId = UUID.randomUUID()

    private class Store : FavoriteRepository {
        val records = mutableMapOf<Pair<UUID, UUID>, Favorite>()

        override suspend fun find(
            userId: UUID,
            mediaId: UUID,
        ) = records[userId to mediaId]

        override suspend fun put(favorite: Favorite): Favorite = records.getOrPut(favorite.userId to favorite.mediaId) { favorite }

        override suspend fun remove(
            userId: UUID,
            mediaId: UUID,
        ) {
            records.remove(userId to mediaId)
        }

        override suspend fun list(
            userId: UUID,
            limit: Int,
            offset: Int,
        ) = records.values
            .filter { it.userId == userId }
            .sortedByDescending { it.createdAt }
            .drop(offset)
            .take(limit)
    }

    @Test fun favoritesAreIndependentOfProgressIdempotentAndOwnerScoped() =
        runBlocking {
            val store = Store()
            val service = ManageFavorites(store, MediaLookup { MediaDetails(it, 26) }, UserLookup { true })
            val first = service.set(user, mediaId, true)
            assertNotNull(first)
            assertEquals(first, service.set(user, mediaId, true))
            assertEquals(1, store.records.size)
            assertNull(service.find(another, mediaId))
            service.set(another, mediaId, false)
            assertEquals(first, service.find(user, mediaId))
            assertEquals(listOf(first), service.list(user, 20, 0))
            assertTrue(service.list(another, 20, 0).isEmpty())
            service.set(user, mediaId, false)
            service.set(user, mediaId, false)
            assertNull(service.find(user, mediaId))
        }

    @Test fun unavailableOrMissingMediaCannotCreateFavorite() =
        runBlocking {
            val store = Store()
            val service = ManageFavorites(store, MediaLookup { null }, UserLookup { true })
            assertFailsWith<LibraryMediaNotFoundException> { service.set(user, mediaId, true) }
            assertTrue(store.records.isEmpty())
            val missingUser = ManageFavorites(store, MediaLookup { MediaDetails(it, 1) }, UserLookup { false })
            assertFailsWith<LibraryUserNotFoundException> { missingUser.set(user, mediaId, true) }
            assertTrue(store.records.isEmpty())
        }

    @Test fun listRejectsUnboundedOrNegativePagination() =
        runBlocking {
            val service = ManageFavorites(Store(), MediaLookup { MediaDetails(it, 1) }, UserLookup { true })
            assertFailsWith<InvalidLibraryEntryException> { service.list(user, 0, 0) }
            assertFailsWith<InvalidLibraryEntryException> { service.list(user, 101, 0) }
            assertFailsWith<InvalidLibraryEntryException> { service.list(user, 20, -1) }
        }
}
