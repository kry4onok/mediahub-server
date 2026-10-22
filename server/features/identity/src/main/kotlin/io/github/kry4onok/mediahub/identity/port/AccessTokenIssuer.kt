package io.github.kry4onok.mediahub.identity.port

import java.time.Instant
import java.util.UUID

fun interface AccessTokenIssuer {
    fun issue(userId: UUID): IssuedAccessToken
}

data class IssuedAccessToken(
    val value: String,
    val expiresAt: Instant,
)
