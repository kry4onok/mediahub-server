package io.github.kry4onok.mediahub.identity.infrastructure.security

import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import io.github.kry4onok.mediahub.identity.port.AccessTokenIssuer
import io.github.kry4onok.mediahub.identity.port.IssuedAccessToken
import java.time.Clock
import java.time.Duration
import java.util.Date
import java.util.UUID

class JwtAccessTokenService(
    secret: String,
    private val issuer: String,
    private val audience: String,
    private val ttl: Duration,
    private val clock: Clock = Clock.systemUTC(),
) : AccessTokenIssuer {
    private val algorithm: Algorithm

    init {
        require(secret.toByteArray(Charsets.UTF_8).size >= MIN_SECRET_BYTES) {
            "JWT secret must contain at least $MIN_SECRET_BYTES UTF-8 bytes"
        }
        require(issuer.isNotBlank()) { "JWT issuer must not be blank" }
        require(audience.isNotBlank()) { "JWT audience must not be blank" }
        require(!ttl.isZero && !ttl.isNegative) { "JWT TTL must be positive" }
        algorithm = Algorithm.HMAC256(secret)
    }

    override fun issue(userId: UUID): IssuedAccessToken {
        val issuedAt = clock.instant()
        val expiresAt = issuedAt.plus(ttl)
        val token =
            JWT
                .create()
                .withSubject(userId.toString())
                .withIssuer(issuer)
                .withAudience(audience)
                .withIssuedAt(Date.from(issuedAt))
                .withExpiresAt(Date.from(expiresAt))
                .sign(algorithm)

        return IssuedAccessToken(token, expiresAt)
    }

    fun verifier(): JWTVerifier =
        JWT
            .require(algorithm)
            .withIssuer(issuer)
            .withAudience(audience)
            .build()

    private companion object {
        const val MIN_SECRET_BYTES = 32
    }
}
