package io.github.kry4onok.mediahub.identity.infrastructure.persistence

import io.github.kry4onok.mediahub.identity.domain.User
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

@Entity(name = "UserEntity")
@Table(name = "users", schema = "identity")
internal class UserEntity(
    @field:Id
    @field:Column(name = "id", nullable = false, updatable = false)
    var id: UUID,
    @field:Column(name = "email", nullable = false, unique = true, length = 320)
    var email: String,
    @field:Column(name = "display_name", nullable = false, length = 50)
    var displayName: String,
    @field:Column(name = "password_hash", nullable = false, length = 255)
    var passwordHash: String,
    @field:Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: Instant,
) {
    fun toDomain(): User =
        User(
            id = id,
            email = email,
            displayName = displayName,
            passwordHash = passwordHash,
            createdAt = createdAt,
        )

    companion object {
        fun fromDomain(user: User): UserEntity =
            UserEntity(
                id = user.id,
                email = user.email,
                displayName = user.displayName,
                passwordHash = user.passwordHash,
                createdAt = user.createdAt,
            )
    }
}
