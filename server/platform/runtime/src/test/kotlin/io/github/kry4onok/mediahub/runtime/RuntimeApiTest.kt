package io.github.kry4onok.mediahub.runtime

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RuntimeApiTest {
    private val config =
        RuntimeConfig.load(
            "identity",
            mapOf("DATABASE_PASSWORD" to "password", "JWT_SECRET" to "x".repeat(32), "SERVICE_TOKEN" to "y".repeat(32)),
        )

    @Test
    fun `unexpected errors are safe and request identifiers are returned`() =
        testApplication {
            application {
                configureApi(config)
                routing { get("/broken") { error("private implementation detail") } }
            }
            val response = client.get("/broken")
            assertEquals(HttpStatusCode.InternalServerError, response.status)
            assertFalse(response.bodyAsText().contains("private implementation detail"))
            assertTrue(response.bodyAsText().contains("internal_server_error"))
            assertTrue(response.headers["X-Request-ID"].orEmpty().isNotBlank())
        }

    @Test
    fun `protected endpoint rejects missing bearer token`() =
        testApplication {
            application {
                configureApi(config)
                routing { authenticate("auth-jwt") { get("/private") { call.respondText("secret") } } }
            }
            assertEquals(HttpStatusCode.Unauthorized, client.get("/private").status)
        }
}
