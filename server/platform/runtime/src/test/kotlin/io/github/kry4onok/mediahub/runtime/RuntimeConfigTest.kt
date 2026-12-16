package io.github.kry4onok.mediahub.runtime

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class RuntimeConfigTest {
    private val environment =
        mapOf(
            "DATABASE_PASSWORD" to "database-password",
            "JWT_SECRET" to "jwt-secret-with-more-than-thirty-two-bytes",
            "SERVICE_TOKEN" to "service-token-with-more-than-thirty-two-bytes",
        )

    @Test
    fun `configuration is external and service scoped`() {
        val config = RuntimeConfig.load("catalog", environment + ("PORT" to "8085"))
        assertEquals(8085, config.httpPort)
        assertEquals("catalog", config.serviceName)
        assertEquals("jdbc:postgresql://localhost:5432/catalog", config.databaseUrl)
        assertFalse(config.toString().contains("database-password"))
    }

    @Test
    fun `missing or weak secrets fail before startup`() {
        assertFailsWith<IllegalArgumentException> { RuntimeConfig.load("identity", emptyMap()) }
        assertFailsWith<IllegalArgumentException> {
            RuntimeConfig.load("identity", environment + ("JWT_SECRET" to "short"))
        }
        assertFailsWith<IllegalArgumentException> {
            RuntimeConfig.load("identity", environment + ("SERVICE_TOKEN" to "short"))
        }
    }

    @Test
    fun `invalid limits fail instead of starting unhealthy service`() {
        for (pair in listOf("PORT" to "-1", "DATABASE_MAXIMUM_POOL_SIZE" to "0", "RPC_DEADLINE_MS" to "0")) {
            assertFailsWith<IllegalArgumentException> { RuntimeConfig.load("library", environment + pair) }
        }
    }
}
