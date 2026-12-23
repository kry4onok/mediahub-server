package io.github.kry4onok.mediahub.system

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BackendSystemTest {
    private val base = System.getenv("MEDIAHUB_BASE_URL") ?: "http://localhost:18080"
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()

    init {
        require(URI(base).host in setOf("localhost", "127.0.0.1")) { "System tests require an isolated local stack" }
    }

    @Test
    fun `favorites persist independently and external routes enforce authentication`() {
        val token = account()
        val other = account()
        val media = media(token)
        val favorite = "/api/v1/library/favorites/$media"
        request("PUT", favorite).expect(401)
        repeat(2) { request("PUT", favorite, token = token).expect(200) }
        assertEquals("true", request("GET", favorite, token = token).expect(200).obj.text("favorite"))
        assertEquals("false", request("GET", favorite, token = other).expect(200).obj.text("favorite"))
        request("DELETE", favorite, token = other).expect(204)
        val entry = request("POST", "/api/v1/library/items", body("mediaId" to media), token).expect(201).obj.text("id")
        request("DELETE", "/api/v1/library/items/$entry", token = token).expect(204)
        assertEquals("true", request("GET", favorite, token = token).expect(200).obj.text("favorite"))
        val list = request("GET", "/api/v1/library/favorites", token = token).expect(200).json.jsonArray
        assertEquals(media, list.single().jsonObject.text("mediaId"))
        repeat(2) { request("DELETE", favorite, token = token).expect(204) }
        assertEquals("false", request("GET", favorite, token = token).expect(200).obj.text("favorite"))
        request("GET", "/api/v1/catalog/external/ANILIST?query=Cowboy&type=ANIME").expect(401)
        request("GET", "/api/v1/catalog/external/INVALID?query=Cowboy&type=ANIME", token = token).expect(400)
    }

    @Test
    fun `account catalog library progress and asynchronous rating work end to end`() {
        val token = account()
        request("GET", "/api/v1/identity/me", token = token).expect(200)
        val profile = request("PATCH", "/api/v1/identity/me", body("displayName" to "Updated User"), token).expect(200).obj
        assertEquals("Updated User", profile.text("displayName"))
        val media = media(token)
        val created = request("POST", "/api/v1/library/items", body("mediaId" to media), token).expect(201).obj
        assertEquals("PLANNED", created.text("status"))
        assertEquals(0, created.number("progress"))
        val id = created.text("id")
        assertEquals(id, request("GET", "/api/v1/library/items/$id", token = token).expect(200).obj.text("id"))
        assertEquals(id, request("GET", "/api/v1/library/items/by-media/$media", token = token).expect(200).obj.text("id"))
        var entry =
            request(
                "PATCH",
                "/api/v1/library/items/$id",
                body("version" to 0, "progress" to 3, "rating" to 9),
                token,
            ).expect(200).obj
        assertEquals("IN_PROGRESS", entry.text("status"))
        assertEquals(1L, entry.getValue("version").jsonPrimitive.long)
        awaitRating(media, 9.0, 1)
        entry = request("PATCH", "/api/v1/library/items/$id", body("version" to 1, "progress" to 12), token).expect(200).obj
        assertEquals("COMPLETED", entry.text("status"))
        request("PATCH", "/api/v1/library/items/$id", body("version" to 2, "clearRating" to true), token).expect(200)
        awaitRating(media, null, 0)
        request("POST", "/api/v1/library/items", body("mediaId" to media), token).expect(409)
        request("DELETE", "/api/v1/library/items/$id", token = token).expect(204)
        assertEquals("library_entry_not_found", request("GET", "/api/v1/library/items/$id", token = token).expect(404).obj.text("code"))
        assertEquals(
            "library_entry_not_found",
            request("GET", "/api/v1/library/items/by-media/$media", token = token).expect(404).obj.text("code"),
        )
        assertTrue(
            request("GET", "/api/v1/library/items", token = token)
                .expect(200)
                .json.jsonArray
                .isEmpty(),
        )
    }

    @Test
    fun `validation ownership and optimistic locking protect persisted state`() {
        request("GET", "/api/v1/library/items").expect(401)
        request(
            "POST",
            "/api/v1/identity/register",
            body("email" to "invalid", "password" to "ValidPassword123", "displayName" to "User"),
        ).expect(400)
        val token = account()
        val other = account()
        val media = media(token)
        val id = request("POST", "/api/v1/library/items", body("mediaId" to media), token).expect(201).obj.text("id")
        request("PATCH", "/api/v1/library/items/$id", body("version" to 0, "progress" to 2), other).expect(404)
        request("DELETE", "/api/v1/library/items/$id", token = other).expect(404)
        request("GET", "/api/v1/library/items/$id", token = other).expect(404)
        request("GET", "/api/v1/library/items/by-media/$media", token = other).expect(404)
        request("PATCH", "/api/v1/library/items/$id", body("version" to 0, "progress" to 1), token).expect(200)
        request("PATCH", "/api/v1/library/items/$id", body("version" to 0, "progress" to 2), token).expect(409)
        request("PATCH", "/api/v1/library/items/$id", body("version" to 1, "progress" to 13), token).expect(400)
        request("PATCH", "/api/v1/library/items/$id", body("version" to 1, "rating" to 11), token).expect(400)
        request("POST", "/api/v1/library/items", "{", token).expect(400)
        val oversized = request("POST", "/api/v1/library/items", "x".repeat(70_000), token).expect(413)
        assertEquals("request_too_large", oversized.obj.text("code"))
        val actual =
            request("GET", "/api/v1/library/items", token = token)
                .expect(200)
                .json.jsonArray
                .single()
                .jsonObject
        assertEquals(1, actual.number("progress"))
        assertEquals(1L, actual.getValue("version").jsonPrimitive.long)
    }

    @Test
    fun `missing resources and unavailable grpc dependencies do not create partial entries`() {
        val token = account()
        val media = media(token)
        request("POST", "/api/v1/library/items", body("mediaId" to UUID.randomUUID().toString()), token).expect(404)
        for (service in listOf("catalog", "identity")) {
            compose("stop", service)
            try {
                assertCleanShutdown(service)
                val failed = request("POST", "/api/v1/library/items", body("mediaId" to media), token)
                assertTrue(failed.status in setOf(503, 504), failed.raw)
                assertTrue(failed.obj.text("code") in setOf("dependency_unavailable", "dependency_timeout"))
                assertTrue(
                    request("GET", "/api/v1/library/items", token = token)
                        .expect(200)
                        .json.jsonArray
                        .isEmpty(),
                )
            } finally {
                compose("start", service)
                awaitReady(service)
            }
        }
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
        while (true) {
            val response = request("POST", "/api/v1/library/items", body("mediaId" to media), token)
            if (response.status == 201) break
            assertTrue(response.status in setOf(503, 504), response.raw)
            assertTrue(response.obj.text("code") in setOf("dependency_unavailable", "dependency_timeout"))
            assertTrue(
                request("GET", "/api/v1/library/items", token = token)
                    .expect(200)
                    .json.jsonArray
                    .isEmpty(),
            )
            check(System.nanoTime() < deadline) { "gRPC connections did not recover: ${response.raw}" }
            Thread.sleep(200)
        }
    }

    @Test
    fun `outbox survives unavailable broker and library restart`() {
        val token = account()
        val media = media(token)
        val id = request("POST", "/api/v1/library/items", body("mediaId" to media), token).expect(201).obj.text("id")
        compose("stop", "kafka")
        try {
            request("PATCH", "/api/v1/library/items/$id", body("version" to 0, "rating" to 10), token).expect(200)
            assertEquals(
                10,
                request("GET", "/api/v1/library/items", token = token)
                    .expect(200)
                    .json.jsonArray
                    .single()
                    .jsonObject
                    .number("rating"),
            )
            compose("stop", "library")
            assertCleanShutdown("library")
            compose("start", "library")
            awaitReady("library")
        } finally {
            compose("start", "kafka")
        }
        awaitRating(media, 10.0, 1, timeoutMillis = 120_000)
    }

    private fun account(): String {
        val email = "it-${UUID.randomUUID()}@example.com"
        request(
            "POST",
            "/api/v1/identity/register",
            body(
                "email" to email,
                "password" to "ValidPassword123",
                "displayName" to "Integration User",
            ),
        ).expect(201)
        return request(
            "POST",
            "/api/v1/identity/login",
            body("email" to email, "password" to "ValidPassword123"),
        ).expect(200).obj.text("accessToken")
    }

    private fun media(token: String): String =
        request(
            "POST",
            "/api/v1/catalog/items",
            body(
                "provider" to "TMDB",
                "externalId" to UUID.randomUUID().toString(),
                "type" to "SERIES",
                "title" to "Integration series",
                "totalUnits" to 12,
                "externalRating" to 8.4,
            ),
            token,
        ).expect(201).obj.text("id")

    private fun awaitRating(
        id: String,
        rating: Double?,
        count: Long,
        timeoutMillis: Long = 30_000,
    ) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
        var latest = ""
        while (System.nanoTime() < deadline) {
            val response = request("GET", "/api/v1/catalog/items/$id").expect(200)
            latest = response.raw
            val value = response.obj["communityRating"]
            val actualRating = if (value == JsonNull || value == null) null else value.jsonPrimitive.double
            if (actualRating == rating &&
                response.obj
                    .getValue("ratingsCount")
                    .jsonPrimitive.long == count
            ) {
                return
            }
            Thread.sleep(200)
        }
        error("Rating did not converge: $latest")
    }

    private fun awaitReady(service: String) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60)
        while (System.nanoTime() < deadline) {
            val ready = runCatching { request("GET", "/api/v1/$service/health/ready").status == 200 }.getOrDefault(false)
            if (ready) return
            Thread.sleep(200)
        }
        error("$service did not become ready")
    }

    private fun assertCleanShutdown(service: String) {
        val logs = compose("logs", "--no-color", service)
        assertTrue("RejectedExecutionException" !in logs, logs.takeLast(6000))
        assertTrue("Exception thrown during engine stop" !in logs, logs.takeLast(6000))
    }

    private fun compose(vararg arguments: String): String {
        require(System.getenv("MEDIAHUB_ALLOW_SERVICE_CONTROL") == "1") { "Use scripts/test-system.sh for service failure tests" }
        val project = System.getenv("MEDIAHUB_COMPOSE_PROJECT") ?: error("An isolated Compose project is required")
        require(project.startsWith("mediahub-it-")) { "Refusing to control a non-test project" }
        val root = Path.of(System.getProperty("mediahub.server.dir"))
        val outputFile = Files.createTempFile("mediahub-compose-", ".log")
        try {
            val process =
                ProcessBuilder(
                    listOf(
                        "docker",
                        "compose",
                        "-p",
                        project,
                        "--env-file",
                        root.resolve(".env").toString(),
                        "-f",
                        root.resolve("compose.yaml").toString(),
                    ) + arguments,
                ).directory(root.toFile()).redirectErrorStream(true).redirectOutput(outputFile.toFile()).start()
            if (!process.waitFor(45, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                error("Compose command timed out")
            }
            val output = Files.readString(outputFile)
            assertEquals(0, process.exitValue(), output)
            return output
        } finally {
            Files.deleteIfExists(outputFile)
        }
    }

    private fun request(
        method: String,
        path: String,
        body: String? = null,
        token: String? = null,
    ): Response {
        val builder = HttpRequest.newBuilder(URI(base + path)).timeout(Duration.ofSeconds(12))
        token?.let { builder.header("Authorization", "Bearer $it") }
        if (body != null) builder.header("Content-Type", "application/json")
        builder.method(method, body?.let(HttpRequest.BodyPublishers::ofString) ?: HttpRequest.BodyPublishers.noBody())
        val response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString())
        return Response(response.statusCode(), response.body())
    }

    private fun body(vararg fields: Pair<String, Any?>): String =
        JsonObject(
            fields.associate { (key, value) ->
                key to
                    when (value) {
                        null -> JsonNull
                        is Number -> JsonPrimitive(value)
                        is Boolean -> JsonPrimitive(value)
                        else -> JsonPrimitive(value.toString())
                    }
            },
        ).toString()

    private class Response(
        val status: Int,
        val raw: String,
    ) {
        val json: JsonElement get() = Json.parseToJsonElement(raw)
        val obj: JsonObject get() = json.jsonObject

        fun expect(expected: Int) = apply { assertEquals(expected, status, raw) }
    }

    private fun JsonObject.text(name: String) = getValue(name).jsonPrimitive.content

    private fun JsonObject.number(name: String) = getValue(name).jsonPrimitive.int
}
