package io.github.kry4onok.mediahub.contracts

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class EventContractTest {
    private val valid =
        """
{
  "schemaVersion":1,
  "eventId":"3d2c9c3e-1242-4c0b-821c-702ef0ab5887",
  "entryId":"54fa5823-62bb-48b3-a897-09abf16e299b",
  "mediaId":"ff39b2da-0a40-4460-9e2f-aee4cf16853d",
  "aggregateVersion":2,
  "rating":9,
  "deleted":false,
  "occurredAt":"2026-12-16T12:00:00Z"
}
        """.trimIndent()

    @Test
    fun `versioned event accepts valid snapshot and rejects unsafe values`() {
        val event = Json.decodeFromString<LibraryEntryChanged>(valid)
        assertEquals(9, event.rating)
        assertEquals(2L, event.aggregateVersion)
        for (invalid in listOf(
            valid.replace("\"schemaVersion\":1", "\"schemaVersion\":2"),
            valid.replace("\"rating\":9", "\"rating\":11"),
            valid.replace("\"aggregateVersion\":2", "\"aggregateVersion\":-1"),
            valid.replace("54fa5823-62bb-48b3-a897-09abf16e299b", "invalid"),
        )) {
            assertFailsWith<IllegalArgumentException> { Json.decodeFromString<LibraryEntryChanged>(invalid) }
        }
    }
}
