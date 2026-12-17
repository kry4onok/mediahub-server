package io.github.kry4onok.mediahub.client.feature.auth

import io.github.kry4onok.mediahub.client.core.network.ApiClient
import io.github.kry4onok.mediahub.client.core.network.ServerAddress
import io.github.kry4onok.mediahub.client.core.session.SessionController
import io.github.kry4onok.mediahub.client.core.session.SessionStore
import io.github.kry4onok.mediahub.client.feature.profile.ProfileViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AuthSessionTest {
    private val user = """{"id":"u1","email":"reader@example.com","displayName":"Читатель","createdAt":"2026-12-17T00:00:00Z"}"""
    private val auth get() = """{"accessToken":"secret","expiresAt":"2030-01-01T00:00:00Z","user":$user}"""

    private fun MockRequestHandleScope.response(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
    ) = respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private class Store : SessionStore {
        val values = mutableMapOf<String, String>()

        override suspend fun read(origin: String) = values[origin]

        override suspend fun write(
            origin: String,
            token: String,
        ) {
            values[origin] = token
        }

        override suspend fun clear(origin: String) {
            values.remove(origin)
        }
    }

    private fun controller(
        store: Store = Store(),
        handler: suspend MockRequestHandleScope.(io.ktor.client.request.HttpRequestData) -> io.ktor.client.request.HttpResponseData,
    ): SessionController =
        SessionController(ServerAddress.parse("http://localhost:8080"), store) { address, token ->
            ApiClient(
                address,
                HttpClient(
                    MockEngine(
                        MockEngineConfig().apply {
                            dispatcher = Dispatchers.Unconfined
                            addHandler(handler)
                        },
                    ),
                ),
            ) { token }
        }

    @Test fun validatesUtf8PasswordAndUnicodeCodePoints() {
        assertNotNull(AuthValidation.email("broken"))
        assertNull(AuthValidation.email("reader@example.com"))
        assertNotNull(AuthValidation.password("short"))
        assertNotNull(AuthValidation.password("я".repeat(37)))
        assertNull(AuthValidation.password("я".repeat(36)))
        assertNull(AuthValidation.name("😀".repeat(50)))
        assertNotNull(AuthValidation.name("😀".repeat(51)))
        assertNotNull(AuthValidation.name(" Я "))
    }

    @Test fun doubleTapSendsOneLoginAndFailureKeepsInput() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            var calls = 0
            val session =
                controller {
                    calls++
                    gate.await()
                    response("""{"code":"invalid_credentials","message":"bad"}""", HttpStatusCode.Unauthorized)
                }
            val vm = AuthViewModel(session.authRepository(), false, backgroundScope)
            vm.email("reader@example.com")
            vm.password("password123")
            vm.submit()
            vm.submit()
            runCurrent()
            assertTrue(vm.state.value.pending)
            assertEquals(1, calls)
            gate.complete(Unit)
            advanceUntilIdle()
            runCurrent()
            assertFalse(vm.state.value.pending)
            assertEquals("password123", vm.state.value.password)
            assertNotNull(vm.state.value.error)
            assertNull(session.state.value.user)
        }

    @Test fun registeredThenLoginFailureOffersExplicitLoginWithoutRegisterReplay() =
        runTest {
            var registrations = 0
            var logins = 0
            val session =
                controller { request ->
                    if (request.url.encodedPath.endsWith("register")) {
                        registrations++
                        response(user, HttpStatusCode.Created)
                    } else {
                        logins++
                        response("""{"code":"unavailable","message":"down"}""", HttpStatusCode.ServiceUnavailable)
                    }
                }
            val vm = AuthViewModel(session.authRepository(), true, backgroundScope)
            vm.email("reader@example.com")
            vm.password("password123")
            vm.name("Читатель")
            vm.submit()
            runCurrent()
            advanceUntilIdle()
            runCurrent()
            assertEquals(1, registrations)
            assertEquals(1, logins)
            assertEquals(AuthRecovery.LOGIN_CREATED_ACCOUNT, vm.state.value.recovery)
            vm.submit()
            runCurrent()
            assertEquals(1, registrations)
            vm.loginExisting()
            runCurrent()
            advanceUntilIdle()
            runCurrent()
            assertEquals(1, registrations)
            assertEquals(2, logins)
        }

    @Test fun unknownRegistrationNeverAutomaticallyRegistersAgain() =
        runTest {
            var calls = 0
            val session =
                controller {
                    calls++
                    throw javaLikeNetworkError()
                }
            val vm = AuthViewModel(session.authRepository(), true, backgroundScope)
            vm.email("reader@example.com")
            vm.password("password123")
            vm.name("Читатель")
            vm.submit()
            runCurrent()
            advanceUntilIdle()
            runCurrent()
            assertEquals(AuthRecovery.LOGIN_TO_CHECK, vm.state.value.recovery)
            vm.submit()
            runCurrent()
            assertEquals(1, calls)
            assertEquals("reader@example.com", vm.state.value.email)
        }

    private fun javaLikeNetworkError() = IllegalStateException("connection closed")

    @Test fun restoreNetworkFailurePreservesTokenAndRetryRestoresUser() =
        runTest {
            val store = Store()
            store.values["http://localhost:8080"] = "secret"
            var failed = true
            val session = controller(store) { if (failed) throw javaLikeNetworkError() else response(user) }
            session.restore()
            assertNull(session.state.value.user)
            assertTrue(session.state.value.canRestore)
            assertNotNull(session.state.value.error)
            assertEquals("secret", store.values["http://localhost:8080"])
            failed = false
            session.restore()
            assertEquals(
                "u1",
                session.state.value.user
                    ?.id,
            )
        }

    @Test fun unauthorizedRestoreClearsPersistedToken() =
        runTest {
            val store = Store()
            store.values["http://localhost:8080"] = "secret"
            val session = controller(store) { response("""{"code":"unauthorized","message":"expired"}""", HttpStatusCode.Unauthorized) }
            session.restore()
            assertTrue(store.values.isEmpty())
            assertFalse(session.state.value.canRestore)
        }

    @Test fun oldOriginLoginCannotSaveOrPublishIntoNewSession() =
        runTest {
            val store = Store()
            store.values["http://localhost:9090"] = "previous-target-session"
            val gate = CompletableDeferred<Unit>()
            val session =
                controller(store) {
                    gate.await()
                    response(auth)
                }
            val repository = session.authRepository()
            val job =
                launch {
                    try {
                        repository.login("reader@example.com", "password123")
                    } catch (_: CancellationException) {
                    }
                }
            runCurrent()
            session.changeServer(ServerAddress.parse("http://localhost:9090"))
            gate.complete(Unit)
            job.join()
            assertNull(session.state.value.user)
            assertTrue(store.values.isEmpty())
            assertEquals("http://localhost:9090", session.state.value.address.origin)
        }

    @Test fun old401DoesNotClearNewLoginOnSameOrigin() =
        runTest {
            val store = Store()
            val gate = CompletableDeferred<Unit>()
            var blockProfile = false
            val session =
                controller(store) { request ->
                    if (request.url.encodedPath.endsWith("login")) {
                        response(auth)
                    } else if (blockProfile) {
                        gate.await()
                        response("""{"code":"unauthorized","message":"expired"}""", HttpStatusCode.Unauthorized)
                    } else {
                        response(user)
                    }
                }
            session.authRepository().login("reader@example.com", "password123")
            val old = session.lease()
            blockProfile = true
            val job =
                launch {
                    try {
                        session.request(old) { profile() }
                    } catch (_: Exception) {
                    }
                }
            runCurrent()
            session.signOut()
            session.authRepository().login("reader@example.com", "password123")
            gate.complete(Unit)
            job.join()
            assertEquals(
                "u1",
                session.state.value.user
                    ?.id,
            )
            assertEquals("secret", store.values["http://localhost:8080"])
        }

    @Test fun profileFailureKeepsDraftAndUnknownResultMustBeReadBeforeSavingAgain() =
        runTest {
            var patches = 0
            val session =
                controller { request ->
                    when {
                        request.url.encodedPath.endsWith("login") -> response(auth)
                        request.method == HttpMethod.Patch -> {
                            patches++
                            throw javaLikeNetworkError()
                        }
                        else -> response(user)
                    }
                }
            session.authRepository().login("reader@example.com", "password123")
            val vm = ProfileViewModel(session, backgroundScope)
            vm.name("Новое имя")
            vm.save()
            runCurrent()
            advanceUntilIdle()
            runCurrent()
            assertEquals("Новое имя", vm.state.value.name)
            assertTrue(vm.state.value.uncertain)
            vm.save()
            runCurrent()
            assertEquals(1, patches)
            vm.reconcile()
            runCurrent()
            advanceUntilIdle()
            runCurrent()
            assertFalse(vm.state.value.uncertain)
            assertEquals("Новое имя", vm.state.value.name)
            assertNotNull(vm.state.value.message)
        }
}
