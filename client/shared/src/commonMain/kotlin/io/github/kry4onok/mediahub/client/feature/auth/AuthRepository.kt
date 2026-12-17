package io.github.kry4onok.mediahub.client.feature.auth

interface AuthRepository {
    suspend fun register(
        email: String,
        password: String,
        name: String,
    )

    suspend fun login(
        email: String,
        password: String,
    )
}
