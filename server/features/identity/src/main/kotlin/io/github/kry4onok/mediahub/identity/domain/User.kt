package io.github.kry4onok.mediahub.identity.domain
import java.time.Instant
import java.util.UUID

data class User(
    val id: UUID,
    val email: String,
    val displayName: String,
    val passwordHash: String,
    val createdAt: Instant,
) {
    override fun toString(): String = "User(id='$id', email='$email', displayName='$displayName')"
}
