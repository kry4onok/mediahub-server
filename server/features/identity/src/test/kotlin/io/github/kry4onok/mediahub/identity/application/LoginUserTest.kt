package io.github.kry4onok.mediahub.identity.application

import io.github.kry4onok.mediahub.identity.application.error.InvalidCredentialsException
import io.github.kry4onok.mediahub.identity.domain.User
import io.github.kry4onok.mediahub.identity.port.AccessTokenIssuer
import io.github.kry4onok.mediahub.identity.port.IssuedAccessToken
import io.github.kry4onok.mediahub.identity.port.PasswordHasher
import io.github.kry4onok.mediahub.identity.port.UserRepository
import kotlinx.coroutines.runBlocking
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LoginUserTest {
    @Test
    fun `login normalizes email verifies password and issues token`(): Unit =
        runBlocking {
            val repository = LoginFakeUserRepository(USER)
            val passwordHasher = LoginFakePasswordHasher()
            val tokenIssuer =
                AccessTokenIssuer { userId ->
                    assertEquals(USER.id, userId)
                    TOKEN
                }

            val result =
                LoginUser(repository, passwordHasher, tokenIssuer)
                    .login(" User@Example.com ", "correct-password")

            assertEquals(USER, result.user)
            assertEquals(TOKEN, result.accessToken)
            assertEquals("user@example.com", repository.lastEmail)
            assertEquals("correct-password" to USER.passwordHash, passwordHasher.lastMatch)
        }

    @Test
    fun `login rejects unknown email without checking password`(): Unit =
        runBlocking {
            val passwordHasher = LoginFakePasswordHasher()
            val loginUser =
                LoginUser(
                    LoginFakeUserRepository(null),
                    passwordHasher,
                    AccessTokenIssuer { error("Token must not be issued") },
                )

            assertFailsWith<InvalidCredentialsException> {
                loginUser.login("missing@example.com", "some-password")
            }
            assertEquals(null, passwordHasher.lastMatch)
        }

    @Test
    fun `login rejects incorrect password`(): Unit =
        runBlocking {
            val loginUser =
                LoginUser(
                    LoginFakeUserRepository(USER),
                    LoginFakePasswordHasher(),
                    AccessTokenIssuer { error("Token must not be issued") },
                )

            assertFailsWith<InvalidCredentialsException> {
                loginUser.login("user@example.com", "wrong-password")
            }
        }

    private companion object {
        val USER =
            User(
                id = UUID.fromString("89eb1048-f4c3-467a-9f60-a3dc4985e98e"),
                email = "user@example.com",
                displayName = "Alex",
                passwordHash = "stored-hash",
                createdAt = Instant.parse("2026-10-20T12:00:00Z"),
            )
        val TOKEN =
            IssuedAccessToken(
                value = "signed-token",
                expiresAt = Instant.parse("2026-10-20T13:00:00Z"),
            )
    }
}

private class LoginFakeUserRepository(
    private val user: User?,
) : UserRepository {
    var lastEmail: String? = null

    override suspend fun findByEmail(email: String): User? {
        lastEmail = email
        return user?.takeIf { it.email == email }
    }

    override suspend fun findById(id: UUID): User? = user?.takeIf { it.id == id }

    override suspend fun create(user: User): User = error("Not used")

    override suspend fun updateDisplayName(
        id: UUID,
        displayName: String,
    ): User? = error("Not used")
}

private class LoginFakePasswordHasher : PasswordHasher {
    var lastMatch: Pair<String, String>? = null

    override suspend fun hash(password: String): String = error("Not used")

    override suspend fun matches(
        password: String,
        hash: String,
    ): Boolean {
        lastMatch = password to hash
        return password == "correct-password" && hash == "stored-hash"
    }
}
