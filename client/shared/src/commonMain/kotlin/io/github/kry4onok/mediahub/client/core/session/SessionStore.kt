package io.github.kry4onok.mediahub.client.core.session

/** Persist only the token for a normalized server origin; never store the user's password. */
interface SessionStore {
    suspend fun read(origin: String): String?

    suspend fun write(
        origin: String,
        token: String,
    )

    suspend fun clear(origin: String)
}
