package io.github.kry4onok.mediahub.client.ui.navigation

import io.github.kry4onok.mediahub.client.core.network.ApiClient
import io.github.kry4onok.mediahub.client.core.network.ServerAddress
import io.github.kry4onok.mediahub.client.core.session.SessionController
import io.github.kry4onok.mediahub.client.core.session.SessionStore
import io.github.kry4onok.mediahub.client.feature.settings.ServerConnectionViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class NavigationActionsTest {
    private class Store : SessionStore {
        var token: String? = null
        var clearGate: CompletableDeferred<Unit>? = null

        override suspend fun read(origin: String) = token

        override suspend fun write(
            origin: String,
            token: String,
        ) {
            this.token = token
        }

        override suspend fun clear(origin: String) {
            clearGate?.await()
            token = null
        }
    }

    @Test fun dirtyEditorExitCanBeCancelledAndPendingRequestCannotBeDiscarded() {
        val guard = EditorExitGuard()
        assertFalse(guard.request(dirty = true, pending = false, unresolved = false))
        assertTrue(guard.state.value)
        guard.dismiss()
        assertFalse(guard.state.value)
        assertFalse(guard.confirm())
        assertFalse(guard.request(dirty = true, pending = true, unresolved = false))
        assertFalse(guard.state.value)
        assertFalse(guard.request(dirty = false, pending = false, unresolved = true))
        assertTrue(guard.state.value)
        assertTrue(guard.confirm())
        assertFalse(guard.state.value)
        assertTrue(guard.request(dirty = false, pending = false, unresolved = false))
    }

    @Test fun logoutCompletesSecureCleanupEvenWhenNavigationCancelsCaller() =
        runTest {
            val store = Store()
            store.token = "secret"
            val gate = CompletableDeferred<Unit>()
            store.clearGate = gate
            val session = SessionController(ServerAddress.parse("http://localhost:8080"), store) { _, _ -> error("no HTTP") }
            val before = session.state.value.generation
            val logout = launch { session.signOut() }
            runCurrent()
            logout.cancel()
            gate.complete(Unit)
            logout.join()
            assertNull(store.token)
            assertFalse(session.state.value.cleanupRequired)
            assertTrue(session.state.value.generation > before)
        }

    @Test fun serverChangeRequiresConfirmationAndPersistsOnlyCanonicalOrigin() =
        runTest {
            var persisted: String? = null
            var requests = 0
            val factory = { address: ServerAddress, token: String? ->
                ApiClient(
                    address,
                    HttpClient(
                        MockEngine(
                            MockEngineConfig().apply {
                                dispatcher = Dispatchers.Unconfined
                                addHandler { request ->
                                    requests++
                                    assertNull(request.headers[HttpHeaders.Authorization])
                                    respond("[]", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                                }
                            },
                        ),
                    ),
                ) { token }
            }
            val session =
                SessionController(ServerAddress.parse("http://localhost:8080"), Store(), factory, saveAddress = {
                    persisted =
                        it.origin
                })
            val vm = ServerConnectionViewModel(session, factory, true, backgroundScope)
            vm.address("http://user:password@localhost")
            vm.check()
            runCurrent()
            assertNotNull(vm.state.value.addressError)
            assertEquals(0, requests)
            vm.address(" http://LOCALHOST:9090/ ")
            vm.check()
            runCurrent()
            assertEquals(1, requests)
            assertNotNull(vm.state.value.message)
            vm.save()
            assertTrue(vm.state.value.confirmChange)
            assertNull(persisted)
            vm.cancelChange()
            assertEquals("http://localhost:8080", session.state.value.address.origin)
            vm.save()
            vm.confirmChange()
            runCurrent()
            assertEquals("http://localhost:9090", persisted)
            assertEquals(persisted, session.state.value.address.origin)
        }

    @Test fun releaseConnectionRequiresHttps() =
        runTest {
            val factory = { _: ServerAddress, _: String? -> error("HTTP must not start") }
            val session = SessionController(ServerAddress.parse("https://localhost"), Store(), factory)
            val vm = ServerConnectionViewModel(session, factory, false, backgroundScope)
            vm.address("http://localhost:8080")
            vm.check()
            vm.save()
            runCurrent()
            assertNotNull(vm.state.value.addressError)
            assertFalse(vm.state.value.confirmChange)
        }
}
