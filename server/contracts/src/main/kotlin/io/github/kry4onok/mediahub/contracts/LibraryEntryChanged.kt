package io.github.kry4onok.mediahub.contracts

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.util.UUID

val eventJson =
    Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

@Serializable
data class LibraryEntryChanged(
    val schemaVersion: Int,
    val eventId: String,
    val entryId: String,
    val mediaId: String,
    val aggregateVersion: Long,
    val rating: Int?,
    val deleted: Boolean,
    val occurredAt: String,
) {
    init {
        require(schemaVersion == 1) { "Unsupported event schema version" }
        require(aggregateVersion >= 0) { "Aggregate version must not be negative" }
        require(rating == null || rating in 1..10) { "Rating must be between 1 and 10" }
        for (value in listOf(eventId, entryId, mediaId)) {
            require(UUID.fromString(value).toString().equals(value, ignoreCase = true)) { "Invalid event identifier" }
        }
        require(runCatching { Instant.parse(occurredAt) }.isSuccess) { "Invalid event timestamp" }
    }
}
