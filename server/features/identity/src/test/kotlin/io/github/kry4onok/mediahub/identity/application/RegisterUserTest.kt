package io.github.kry4onok.mediahub.identity.application

import io.github.kry4onok.mediahub.identity.application.error.EmailAlreadyExistsException
import io.github.kry4onok.mediahub.identity.application.error.InvalidDisplayNameException
import io.github.kry4onok.mediahub.identity.application.error.InvalidEmailException
import io.github.kry4onok.mediahub.identity.application.error.InvalidPasswordException
import io.github.kry4onok.mediahub.identity.domain.User
import io.github.kry4onok.mediahub.identity.port.PasswordHasher
import io.github.kry4onok.mediahub.identity.port.UserRepository
import kotlinx.coroutines.runBlocking
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RegisterUserTest {
    @Test
    fun `register creates user with normalized data`() {
        runBlocking {
            val repository = FakeUserRepository()
            val passwordHasher = FakePasswordHasher()
            val registerUser = createRegisterUser(repository, passwordHasher)

            val user =
                registerUser.register(
                    email = " User@Example.com ",
                    password = "password123",
                    displayName = " Alex ",
                )

            assertEquals(FIXED_USER_ID, user.id)
            assertEquals("user@example.com", user.email)
            assertEquals("Alex", user.displayName)
            assertEquals("hashed_password123", user.passwordHash)
            assertEquals(FIXED_INSTANT, user.createdAt)
            assertEquals(listOf("password123"), passwordHasher.hashedPasswords)
            assertEquals(listOf(user), repository.createdUsers)
            assertEquals(user, repository.findByEmail("user@example.com"))
        }
    }

    @Test
    fun `register rejects invalid email`() {
        runBlocking {
            val repository = FakeUserRepository()
            val passwordHasher = FakePasswordHasher()
            val registerUser = createRegisterUser(repository, passwordHasher)

            assertFailsWith<InvalidEmailException> {
                registerUser.register(
                    email = "invalid-email",
                    password = "password123",
                    displayName = "Alex",
                )
            }

            assertEquals(emptyList(), passwordHasher.hashedPasswords)
            assertEquals(emptyList(), repository.createdUsers)
        }
    }

    @Test
    fun `register rejects already registered email`() {
        runBlocking {
            val existingUser =
                User(
                    id = UUID.fromString("6f4c201f-3415-4f07-a397-6737bbb2c232"),
                    email = "user@example.com",
                    displayName = "Existing user",
                    passwordHash = "existing_hash",
                    createdAt = FIXED_INSTANT,
                )
            val repository = FakeUserRepository(listOf(existingUser))
            val passwordHasher = FakePasswordHasher()
            val registerUser = createRegisterUser(repository, passwordHasher)

            assertFailsWith<EmailAlreadyExistsException> {
                registerUser.register(
                    email = " USER@example.com ",
                    password = "password123",
                    displayName = "Alex",
                )
            }

            assertEquals(emptyList(), passwordHasher.hashedPasswords)
            assertEquals(emptyList(), repository.createdUsers)
        }
    }

    @Test
    fun `register rejects password shorter than eight characters`() {
        runBlocking {
            val repository = FakeUserRepository()
            val passwordHasher = FakePasswordHasher()
            val registerUser = createRegisterUser(repository, passwordHasher)

            assertFailsWith<InvalidPasswordException> {
                registerUser.register(
                    email = "user@example.com",
                    password = "1234567",
                    displayName = "Alex",
                )
            }

            assertEquals(emptyList(), passwordHasher.hashedPasswords)
            assertEquals(emptyList(), repository.createdUsers)
        }
    }

    @Test
    fun `register rejects password longer than seventy two UTF-8 bytes`() {
        runBlocking {
            val repository = FakeUserRepository()
            val passwordHasher = FakePasswordHasher()
            val registerUser = createRegisterUser(repository, passwordHasher)
            val password = "я".repeat(37)

            assertEquals(74, password.toByteArray(Charsets.UTF_8).size)
            assertFailsWith<InvalidPasswordException> {
                registerUser.register(
                    email = "user@example.com",
                    password = password,
                    displayName = "Alex",
                )
            }

            assertEquals(emptyList(), passwordHasher.hashedPasswords)
            assertEquals(emptyList(), repository.createdUsers)
        }
    }

    @Test
    fun `register accepts password with exactly seventy two UTF-8 bytes`() {
        runBlocking {
            val repository = FakeUserRepository()
            val passwordHasher = FakePasswordHasher()
            val registerUser = createRegisterUser(repository, passwordHasher)
            val password = "a".repeat(72)

            val user =
                registerUser.register(
                    email = "user@example.com",
                    password = password,
                    displayName = "Alex",
                )

            assertEquals(listOf(password), passwordHasher.hashedPasswords)
            assertEquals(listOf(user), repository.createdUsers)
        }
    }

    @Test
    fun `register rejects display name shorter than two characters`() {
        runBlocking {
            val repository = FakeUserRepository()
            val passwordHasher = FakePasswordHasher()
            val registerUser = createRegisterUser(repository, passwordHasher)

            assertFailsWith<InvalidDisplayNameException> {
                registerUser.register(
                    email = "user@example.com",
                    password = "password123",
                    displayName = " A ",
                )
            }

            assertEquals(emptyList(), passwordHasher.hashedPasswords)
            assertEquals(emptyList(), repository.createdUsers)
        }
    }

    @Test
    fun `register rejects display name longer than fifty characters`() {
        runBlocking {
            val repository = FakeUserRepository()
            val passwordHasher = FakePasswordHasher()
            val registerUser = createRegisterUser(repository, passwordHasher)

            assertFailsWith<InvalidDisplayNameException> {
                registerUser.register(
                    email = "user@example.com",
                    password = "password123",
                    displayName = "A".repeat(51),
                )
            }

            assertEquals(emptyList(), passwordHasher.hashedPasswords)
            assertEquals(emptyList(), repository.createdUsers)
        }
    }

    @Test
    fun `display name validation counts Unicode code points for registration and profile`() =
        runBlocking {
            val repository = FakeUserRepository()
            val register = createRegisterUser(repository, FakePasswordHasher())
            assertFailsWith<InvalidDisplayNameException> {
                register.register("user@example.com", "password123", "😀")
            }
            val name = "😀".repeat(50)
            val user = register.register("user@example.com", "password123", name)
            assertEquals(name, user.displayName)
            val update = UpdateUserProfile(repository)
            assertFailsWith<InvalidDisplayNameException> {
                update.updateDisplayName(user.id, "😀")
            }
            assertEquals(name, update.updateDisplayName(user.id, name).displayName)
        }

    private fun createRegisterUser(
        repository: UserRepository,
        passwordHasher: PasswordHasher,
    ): RegisterUser =
        RegisterUser(
            userRepository = repository,
            passwordHasher = passwordHasher,
            clock = FIXED_CLOCK,
            generateId = { FIXED_USER_ID },
        )

    private companion object {
        val FIXED_USER_ID: UUID = UUID.fromString("d98b0e72-8508-4522-92fc-71d643c2a447")
        val FIXED_INSTANT: Instant = Instant.parse("2026-10-19T12:00:00Z")
        val FIXED_CLOCK: Clock = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC)
    }
}

private class FakeUserRepository(
    initialUsers: List<User> = emptyList(),
) : UserRepository {
    private val users = initialUsers.associateByTo(mutableMapOf()) { it.email }
    val createdUsers = mutableListOf<User>()

    override suspend fun findByEmail(email: String): User? = users[email]

    override suspend fun findById(id: UUID): User? = users.values.find { it.id == id }

    override suspend fun create(user: User): User {
        createdUsers += user
        users[user.email] = user
        return user
    }

    override suspend fun updateDisplayName(
        id: UUID,
        displayName: String,
    ): User? {
        val current = users.values.find { it.id == id } ?: return null
        val updated = current.copy(displayName = displayName)
        users[current.email] = updated
        return updated
    }
}

private class FakePasswordHasher : PasswordHasher {
    val hashedPasswords = mutableListOf<String>()

    override suspend fun hash(password: String): String {
        hashedPasswords += password
        return "hashed_$password"
    }

    override suspend fun matches(
        password: String,
        hash: String,
    ): Boolean = hash == "hashed_$password"
}
