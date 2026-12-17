package io.github.kry4onok.mediahub.client.core.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ServerAddressTest {
    @Test
    fun canonicalOriginRetainsPortAndDropsTrailingSlash() {
        assertEquals("http://localhost:8080", ServerAddress.parse(" http://LOCALHOST:8080/ ").origin)
        assertEquals("https://example.com", ServerAddress.parse("https://example.com:443").origin)
    }

    @Test
    fun rejectsCredentialsPathsAndNonHttpSchemes() {
        for (invalid in listOf(
            "",
            "localhost:8080",
            "file:///tmp/api",
            "http://user:pass@localhost:8080",
            "http://localhost:8080/api",
            "https://example.com?token=secret",
        )) {
            assertFailsWith<IllegalArgumentException>(invalid) { ServerAddress.parse(invalid) }
        }
    }
}
