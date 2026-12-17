package io.github.kry4onok.mediahub.client.feature.library

import io.github.kry4onok.mediahub.client.core.network.ApiClient
import io.github.kry4onok.mediahub.client.core.network.LibraryEntryDto
import io.github.kry4onok.mediahub.client.core.network.MediaDto
import io.github.kry4onok.mediahub.client.core.network.ServerAddress
import io.github.kry4onok.mediahub.client.core.session.SessionController
import io.github.kry4onok.mediahub.client.core.session.SessionStore
import io.github.kry4onok.mediahub.client.feature.catalog.CatalogRepository
import io.github.kry4onok.mediahub.client.feature.catalog.CatalogViewModel
import io.github.kry4onok.mediahub.client.feature.catalog.MediaDetailViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryFlowTest {
    private val media = MediaDto("m1", "LOCAL", "one", "ANIME", "Тихий океан", 12, createdAt = "2026-12-17T00:00:00Z")
    private val entry =
        LibraryEntryDto("e1", "m1", "PLANNED", 0, version = 1, createdAt = "2026-12-17T00:00:00Z", updatedAt = "2026-12-17T00:00:00Z")
    private val user = """{"id":"u1","email":"reader@example.com","displayName":"Читатель","createdAt":"2026-12-17T00:00:00Z"}"""
    private val auth get() = """{"accessToken":"secret","expiresAt":"2030-01-01T00:00:00Z","user":$user}"""

    private fun MockRequestHandleScope.json(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
    ) = respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private inner class Fixture {
        var handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { request ->
            when {
                request.url.encodedPath.endsWith("login") -> json(auth)
                request.url.encodedPath.startsWith("/api/v1/catalog/items/") -> json(Json.encodeToString(media))
                else -> json("[]")
            }
        }
        val session =
            SessionController(
                ServerAddress.parse("http://localhost:8080"),
                object : SessionStore {
                    private var token: String? = null

                    override suspend fun read(origin: String) = token

                    override suspend fun write(
                        origin: String,
                        token: String,
                    ) {
                        this.token = token
                    }

                    override suspend fun clear(origin: String) {
                        token = null
                    }
                },
            ) { address, token ->
                ApiClient(
                    address,
                    HttpClient(
                        MockEngine(
                            MockEngineConfig().apply {
                                dispatcher = Dispatchers.Unconfined
                                addHandler { handler(it) }
                            },
                        ),
                    ),
                ) { token }
            }
        val catalog by lazy { CatalogRepository(session) }
        val library by lazy { LibraryRepository(session) }

        suspend fun login() = session.authRepository().login("reader@example.com", "password123")
    }

    @Test fun latestSearchWinsAndCancelledSearchIsSilent() =
        runTest {
            val fixture = Fixture()
            val gate = CompletableDeferred<Unit>()
            var oldStarted = false
            fixture.handler = { request ->
                if (request.url.parameters["query"] == "old") {
                    oldStarted = true
                    gate.await()
                }
                json(Json.encodeToString(listOf(media.copy(title = request.url.parameters["query"].orEmpty()))))
            }
            val vm = CatalogViewModel(fixture.catalog, backgroundScope)
            vm.search("old")
            advanceTimeBy(301)
            runCurrent()
            assertTrue(oldStarted)
            vm.search("new")
            advanceTimeBy(301)
            runCurrent()
            gate.complete(Unit)
            runCurrent()
            assertEquals(
                "new",
                vm.state.value.items
                    .single()
                    .title,
            )
            assertNull(vm.state.value.error)
            assertFalse(vm.state.value.loading)
        }

    @Test fun emptySearchEndsPaginationAndSecondPageAppendsWithoutDuplicates() =
        runTest {
            val fixture = Fixture()
            fixture.handler = { request ->
                val offset = request.url.parameters["offset"]?.toInt() ?: 0
                val page =
                    if (offset == 0) {
                        List(20) { media.copy(id = "m$it") }
                    } else {
                        listOf(media.copy(id = "m20"))
                    }
                json(Json.encodeToString(page))
            }
            val vm = CatalogViewModel(fixture.catalog, backgroundScope)
            vm.reload()
            runCurrent()
            assertTrue(vm.state.value.hasMore)
            vm.loadMore()
            runCurrent()
            assertEquals(21, vm.state.value.items.size)
            assertFalse(vm.state.value.hasMore)
            fixture.handler = { json("[]") }
            vm.search("missing")
            advanceTimeBy(301)
            runCurrent()
            assertTrue(
                vm.state.value.items
                    .isEmpty(),
            )
            assertFalse(vm.state.value.hasMore)
        }

    @Test fun metadataLoadsAtMostFourAtOnceAndPersonalRatingDoesNotBecomeCommunityRating() =
        runTest {
            val fixture = Fixture()
            fixture.login()
            val gate = CompletableDeferred<Unit>()
            var active = 0
            var peak = 0
            fixture.handler = { request ->
                if (request.url.encodedPath ==
                    "/api/v1/library/items"
                ) {
                    json(Json.encodeToString(List(6) { entry.copy(id = "e$it", mediaId = "m$it", rating = 9) }))
                } else {
                    active++
                    peak = maxOf(peak, active)
                    gate.await()
                    active--
                    json(Json.encodeToString(media))
                }
            }
            val vm = LibraryViewModel(fixture.library, fixture.catalog, backgroundScope)
            vm.reload()
            runCurrent()
            assertEquals(4, peak)
            gate.complete(Unit)
            runCurrent()
            assertEquals(6, vm.state.value.rows.size)
            assertTrue(
                vm.state.value.rows
                    .all { it.entry.rating == 9 && it.media?.communityRating == null },
            )
        }

    @Test fun lostAddResponseBlocksDuplicateAndExactReadConfirmsSavedEntry() =
        runTest {
            val fixture = Fixture()
            fixture.login()
            var stored = false
            var posts = 0
            var exactReads = 0
            fixture.handler = { request ->
                when {
                    request.method == HttpMethod.Post -> {
                        posts++
                        stored = true
                        error("response lost")
                    }
                    request.url.encodedPath.contains("by-media") -> {
                        exactReads++
                        if (stored) {
                            json(
                                Json.encodeToString(entry),
                            )
                        } else {
                            json("""{"code":"library_entry_not_found","message":"absent"}""", HttpStatusCode.NotFound)
                        }
                    }
                    else -> json(Json.encodeToString(media))
                }
            }
            val vm = MediaDetailViewModel("m1", fixture.catalog, fixture.library, backgroundScope)
            vm.load()
            runCurrent()
            vm.add()
            vm.add()
            runCurrent()
            assertTrue(vm.state.value.uncertain)
            assertNull(vm.state.value.entry)
            assertEquals(1, posts)
            vm.add()
            runCurrent()
            assertEquals(1, posts)
            vm.reconcile()
            runCurrent()
            assertEquals(
                "e1",
                vm.state.value.entry
                    ?.id,
            )
            assertFalse(vm.state.value.uncertain)
            assertEquals(2, exactReads)
            assertTrue(fixture.library.revision.value > 0)
        }

    @Test fun conflictReloadRebasesOnlyEditedFieldsAndRequiresExplicitSave() =
        runTest {
            val fixture = Fixture()
            fixture.login()
            var patches = 0
            var server = entry
            fixture.handler = { request ->
                when {
                    request.url.encodedPath.startsWith("/api/v1/catalog") -> json(Json.encodeToString(media))
                    request.method == HttpMethod.Patch -> {
                        patches++
                        if (patches ==
                            1
                        ) {
                            server = entry.copy(version = 2, status = "IN_PROGRESS", progress = 4)
                            json("""{"code":"concurrent_library_update","message":"changed"}""", HttpStatusCode.Conflict)
                        } else {
                            val body = Json.parseToJsonElement((request.body as TextContent).text).jsonObject
                            assertEquals("2", body.getValue("version").jsonPrimitive.content)
                            assertEquals("8", body.getValue("rating").jsonPrimitive.content)
                            assertEquals("null", body.getValue("progress").toString())
                            server = server.copy(version = 3, rating = 8)
                            json(Json.encodeToString(server))
                        }
                    }
                    else -> json(Json.encodeToString(server))
                }
            }
            val vm = EntryEditorViewModel("e1", fixture.catalog, fixture.library, backgroundScope)
            vm.load()
            runCurrent()
            vm.rating("8")
            vm.save()
            runCurrent()
            assertTrue(vm.state.value.conflict)
            assertEquals("8", vm.state.value.draft.rating)
            vm.reconcile()
            runCurrent()
            assertEquals(1, patches)
            assertEquals("4", vm.state.value.draft.progress)
            assertEquals("8", vm.state.value.draft.rating)
            assertEquals(
                2,
                vm.state.value.base
                    ?.version,
            )
            vm.save()
            runCurrent()
            assertEquals(2, patches)
            assertEquals(
                3,
                vm.state.value.base
                    ?.version,
            )
        }

    @Test fun lostSaveResponseIsReadBeforeRetryAndRetainsDraft() =
        runTest {
            val fixture = Fixture()
            fixture.login()
            var patches = 0
            var server = entry
            fixture.handler = { request ->
                when {
                    request.url.encodedPath.startsWith("/api/v1/catalog") -> json(Json.encodeToString(media))
                    request.method == HttpMethod.Patch -> {
                        patches++
                        server = entry.copy(rating = 7, version = 2)
                        error("response lost")
                    }
                    else -> json(Json.encodeToString(server))
                }
            }
            val vm = EntryEditorViewModel("e1", fixture.catalog, fixture.library, backgroundScope)
            vm.load()
            runCurrent()
            vm.rating("7")
            vm.save()
            runCurrent()
            assertTrue(vm.state.value.uncertain)
            assertEquals("7", vm.state.value.draft.rating)
            vm.save()
            runCurrent()
            assertEquals(1, patches)
            vm.reconcile()
            runCurrent()
            assertFalse(vm.state.value.uncertain)
            assertEquals(
                2,
                vm.state.value.base
                    ?.version,
            )
            assertNotNull(vm.state.value.message)
            assertEquals(1, patches)
        }

    @Test fun cancelDeletionSendsNothingAndOnlyDomain404ConfirmsLostDelete() =
        runTest {
            val fixture = Fixture()
            fixture.login()
            var deletes = 0
            var missing = "route_not_found"
            fixture.handler = { request ->
                when {
                    request.url.encodedPath.startsWith("/api/v1/catalog") -> json(Json.encodeToString(media))
                    request.method == HttpMethod.Delete -> {
                        deletes++
                        error("response lost")
                    }
                    deletes > 0 -> json("""{"code":"$missing","message":"absent"}""", HttpStatusCode.NotFound)
                    else -> json(Json.encodeToString(entry))
                }
            }
            val vm = EntryEditorViewModel("e1", fixture.catalog, fixture.library, backgroundScope)
            vm.load()
            runCurrent()
            vm.requestDelete()
            vm.cancelDelete()
            vm.confirmDelete()
            runCurrent()
            assertEquals(0, deletes)
            vm.requestDelete()
            vm.confirmDelete()
            vm.confirmDelete()
            runCurrent()
            assertEquals(1, deletes)
            vm.reconcile()
            runCurrent()
            assertFalse(vm.state.value.deleted)
            assertTrue(vm.state.value.uncertain)
            missing = "library_entry_not_found"
            vm.reconcile()
            runCurrent()
            assertTrue(vm.state.value.deleted)
        }

    @Test fun localProgressValidationAndFailedSaveKeepDraft() =
        runTest {
            val fixture = Fixture()
            fixture.login()
            var patches = 0
            fixture.handler = { request ->
                when {
                    request.url.encodedPath.startsWith("/api/v1/catalog") -> json(Json.encodeToString(media))
                    request.method == HttpMethod.Patch -> {
                        patches++
                        json("""{"code":"invalid_library_entry","message":"bad"}""", HttpStatusCode.BadRequest)
                    }
                    else -> json(Json.encodeToString(entry))
                }
            }
            val vm = EntryEditorViewModel("e1", fixture.catalog, fixture.library, backgroundScope)
            vm.load()
            runCurrent()
            vm.progress("99")
            vm.save()
            runCurrent()
            assertEquals(0, patches)
            assertNotNull(vm.state.value.progressError)
            vm.progress("3")
            vm.save()
            vm.save()
            runCurrent()
            assertEquals(1, patches)
            assertEquals("3", vm.state.value.draft.progress)
            assertNotNull(vm.state.value.error)
            assertFalse(vm.state.value.pending)
        }

    @Test fun minimumPersonalRatingFilterIsSentToServerAndMetadataFailureKeepsPersonalData() =
        runTest {
            val fixture = Fixture()
            fixture.login()
            fixture.handler = { request ->
                if (request.url.encodedPath == "/api/v1/library/items") {
                    assertEquals("7", request.url.parameters["minimumRating"])
                    json(Json.encodeToString(listOf(entry.copy(progress = 4, rating = 9, status = "IN_PROGRESS"))))
                } else {
                    json("""{"code":"unavailable","message":"down"}""", HttpStatusCode.ServiceUnavailable)
                }
            }
            val vm = LibraryViewModel(fixture.library, fixture.catalog, backgroundScope)
            vm.minimumRating(7)
            runCurrent()
            val row =
                vm.state.value.rows
                    .single()
            assertEquals(9, row.entry.rating)
            assertEquals(4, row.entry.progress)
            assertNull(row.media)
            assertNotNull(row.error)
        }

    @Test fun repeatedMetadataReadsUseMemoryCacheAndExplicitRefreshReadsServerAgain() =
        runTest {
            val fixture = Fixture()
            var reads = 0
            fixture.handler = {
                reads++
                json(Json.encodeToString(media.copy(ratingsCount = reads.toLong())))
            }
            assertEquals(1, fixture.catalog.media("m1").ratingsCount)
            assertEquals(1, fixture.catalog.media("m1").ratingsCount)
            assertEquals(1, reads)
            assertEquals(2, fixture.catalog.media("m1", refresh = true).ratingsCount)
            assertEquals(2, reads)
        }
}
