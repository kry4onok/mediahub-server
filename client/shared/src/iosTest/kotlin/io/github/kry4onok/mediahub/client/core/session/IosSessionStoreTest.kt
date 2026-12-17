package io.github.kry4onok.mediahub.client.core.session

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IosSessionStoreTest {
    @Test
    fun keychainPersistsByOriginAndClearsOnlySelectedSession() =
        runBlocking {
            val store = IosSessionStore(service = "io.github.kry4onok.mediahub.client.storage-test")
            val first = "https://first.invalid"
            val second = "https://second.invalid"
            try {
                store.write(first, "first-token")
                store.write(second, "second-token")
                assertEquals("first-token", IosSessionStore(service = "io.github.kry4onok.mediahub.client.storage-test").read(first))
                assertEquals("second-token", store.read(second))
                store.clear(first)
                assertNull(store.read(first))
                assertEquals("second-token", store.read(second))
            } finally {
                store.clear(first)
                store.clear(second)
            }
        }
}
