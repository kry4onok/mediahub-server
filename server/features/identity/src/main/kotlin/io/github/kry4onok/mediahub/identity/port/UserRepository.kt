package io.github.kry4onok.mediahub.identity.port
import io.github.kry4onok.mediahub.identity.domain.User
import java.util.UUID

interface UserRepository {
    suspend fun findByEmail(email: String): User?

    suspend fun findById(id: UUID): User?

    suspend fun create(user: User): User

    suspend fun updateDisplayName(
        id: UUID,
        displayName: String,
    ): User?
}
