package io.github.kry4onok.mediahub.library.application

import io.github.kry4onok.mediahub.library.application.error.LibraryUserNotFoundException
import io.github.kry4onok.mediahub.library.port.MediaDetails
import io.github.kry4onok.mediahub.library.port.MediaLookup
import io.github.kry4onok.mediahub.library.port.UserLookup
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class LibraryDependenciesTest {
    private val userId = UUID.randomUUID()
    private val mediaId = UUID.randomUUID()

    @Test
    fun `nonexistent account cannot create a library entry`() =
        runBlocking {
            val repository = FakeLibraryRepository()
            assertFailsWith<LibraryUserNotFoundException> {
                AddLibraryEntry(repository, MediaLookup { MediaDetails(mediaId, 12) }, UserLookup { false })
                    .add(userId, mediaId)
            }
            assertTrue(repository.entries.isEmpty())
        }

    @Test
    fun `independent preconditions run concurrently`() =
        runBlocking {
            val repository = FakeLibraryRepository()
            val userStarted = CompletableDeferred<Unit>()
            val mediaStarted = CompletableDeferred<Unit>()
            val lookup =
                MediaLookup {
                    mediaStarted.complete(Unit)
                    userStarted.await()
                    MediaDetails(mediaId, 12)
                }
            val users =
                UserLookup {
                    userStarted.complete(Unit)
                    mediaStarted.await()
                    true
                }
            val entry = withTimeout(2_000) { AddLibraryEntry(repository, lookup, users).add(userId, mediaId) }
            assertEquals(mediaId, entry.mediaId)
            assertEquals(1, repository.entries.size)
        }

    @Test
    fun `cancelled lookup cancels its sibling and leaves no partial write`() =
        runBlocking {
            val repository = FakeLibraryRepository()
            val started = CompletableDeferred<Unit>()
            var stopped = false
            val lookup =
                MediaLookup {
                    started.complete(Unit)
                    try {
                        delay(60_000)
                        MediaDetails(mediaId, 12)
                    } finally {
                        stopped = true
                    }
                }
            val job = launch { AddLibraryEntry(repository, lookup, UserLookup { true }).add(userId, mediaId) }
            started.await()
            job.cancelAndJoin()
            assertTrue(stopped)
            assertTrue(repository.entries.isEmpty())
        }
}
