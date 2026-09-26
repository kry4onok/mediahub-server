package io.github.kry4onok.mediahub

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals

class ApplicationTest {
    @Test
    fun `health endpoint is available`() = testApplication {
        application {
            module()
        }

        val response = client.get("/health")

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("MediaHub server is running", response.bodyAsText())
    }

    @Test
    fun `feature modules are connected`() = testApplication {
        application {
            module()
        }

        val endpoints = listOf(
            "/api/v1/identity/health",
            "/api/v1/catalog/health",
            "/api/v1/library/health",
        )

        endpoints.forEach { endpoint ->
            assertEquals(HttpStatusCode.OK, client.get(endpoint).status)
        }
    }
}

