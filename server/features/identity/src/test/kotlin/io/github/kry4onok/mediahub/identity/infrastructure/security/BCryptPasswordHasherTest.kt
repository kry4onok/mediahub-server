package io.github.kry4onok.mediahub.identity.infrastructure.security

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class BCryptPasswordHasherTest {
    private val passwordHasher = BCryptPasswordHasher(cost = TEST_COST)

    @Test
    fun `hash creates bcrypt hash that matches original password`() {
        runBlocking {
            val password = "password123"

            val hash = passwordHasher.hash(password)

            assertNotEquals(password, hash)
            assertTrue(hash.startsWith("\$2a\$04\$"))
            assertTrue(passwordHasher.matches(password, hash))
        }
    }

    @Test
    fun `matches rejects wrong password`() {
        runBlocking {
            val hash = passwordHasher.hash("password123")

            assertFalse(passwordHasher.matches("another-password", hash))
        }
    }

    @Test
    fun `hash uses a new salt for every password`() {
        runBlocking {
            val firstHash = passwordHasher.hash("password123")
            val secondHash = passwordHasher.hash("password123")

            assertNotEquals(firstHash, secondHash)
            assertTrue(passwordHasher.matches("password123", firstHash))
            assertTrue(passwordHasher.matches("password123", secondHash))
        }
    }

    @Test
    fun `hash accepts password with exactly seventy two UTF-8 bytes`() {
        runBlocking {
            val password = "a".repeat(72)

            val hash = passwordHasher.hash(password)

            assertTrue(passwordHasher.matches(password, hash))
        }
    }

    @Test
    fun `matches returns false for malformed hash`() {
        runBlocking {
            assertFalse(passwordHasher.matches("password123", "not-a-bcrypt-hash"))
        }
    }

    @Test
    fun `constructor rejects cost outside bcrypt range`() {
        assertFailsWith<IllegalArgumentException> {
            BCryptPasswordHasher(cost = 3)
        }
    }

    @Test
    fun `oversized login password is rejected without server error`() =
        runBlocking {
            val hash = passwordHasher.hash("a".repeat(72))
            assertFalse(passwordHasher.matches("a".repeat(73), hash))
            assertFalse(passwordHasher.matches("я".repeat(37), hash))
        }

    private companion object {
        const val TEST_COST = 4
    }
}
