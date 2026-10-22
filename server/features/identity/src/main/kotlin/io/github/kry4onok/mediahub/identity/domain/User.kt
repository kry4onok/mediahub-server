package io.github.kry4onok.mediahub.identity.domain
import java.util.UUID
import java.time.Instant

data class User(
    val id: UUID,
    val email: String,
    val displayName: String,
    val passwordHash: String,
    val createdAt: Instant,
) {
    override fun toString(): String {
        return "User(id='$id', email='$email', displayName='$displayName')"
    }
}