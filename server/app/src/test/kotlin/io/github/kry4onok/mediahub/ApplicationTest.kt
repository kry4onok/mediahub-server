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
            configureHealthApplication()
        }

        val response = client.get("/health")

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("MediaHub server is running", response.bodyAsText())
    }

    @Test
    fun `root points to Swagger UI`() = testApplication {
        application { configureHealthApplication() }

        val response = client.get("/swagger")

        assertEquals(HttpStatusCode.OK, response.status)
        kotlin.test.assertTrue(response.bodyAsText().contains("Swagger UI"))
    }

}

