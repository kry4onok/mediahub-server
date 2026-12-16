package io.github.kry4onok.mediahub.identity.port

interface PasswordHasher {
    suspend fun hash(password: String): String

    suspend fun matches(
        password: String,
        hash: String,
    ): Boolean
}
