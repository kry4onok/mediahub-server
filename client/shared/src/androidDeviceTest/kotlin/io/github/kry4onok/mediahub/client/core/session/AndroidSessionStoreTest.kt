package io.github.kry4onok.mediahub.client.core.session

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class AndroidSessionStoreTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun encryptedSessionPersistsByOriginAndClearsOnlySelectedServer() =
        runBlocking {
            val preferencesName = "session-integration-test"
            val store = AndroidSessionStore(context, preferencesName)
            val first = "https://first.invalid"
            val second = "https://second.invalid"
            try {
                store.write(first, "first-secret-token")
                store.write(second, "second-secret-token")
                assertEquals("first-secret-token", AndroidSessionStore(context, preferencesName).read(first))
                assertEquals("second-secret-token", store.read(second))
                val disk =
                    context
                        .getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
                        .all.values
                        .joinToString()
                assertFalse(disk.contains("first-secret-token"))
                assertFalse(disk.contains("second-secret-token"))
                store.clear(first)
                assertNull(store.read(first))
                assertEquals("second-secret-token", store.read(second))
            } finally {
                store.clear(first)
                store.clear(second)
            }
        }

    @Test
    fun corruptedCiphertextInvalidatesOnlyThatSessionWithoutCrashing() =
        runBlocking {
            val name = "session-corruption-test"
            val origin = "https://corrupted.invalid"
            val store = AndroidSessionStore(context, name)
            try {
                store.write(origin, "secret-token")
                val preferences = context.getSharedPreferences(name, Context.MODE_PRIVATE)
                val key = preferences.all.keys.single()
                assertTrue(preferences.edit().putString(key, "not-base64-data").commit())
                assertNull(store.read(origin))
                assertFalse(preferences.contains(key))
            } finally {
                store.clear(origin)
            }
        }
}
