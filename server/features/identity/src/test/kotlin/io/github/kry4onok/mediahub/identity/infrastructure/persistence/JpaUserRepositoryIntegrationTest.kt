package io.github.kry4onok.mediahub.identity.infrastructure.persistence

import io.github.kry4onok.mediahub.identity.domain.User
import io.github.kry4onok.mediahub.identity.port.UserEmailConflictException
import jakarta.persistence.EntityManagerFactory
import jakarta.persistence.Persistence
import kotlinx.coroutines.runBlocking
import org.flywaydb.core.Flyway
import org.postgresql.ds.PGSimpleDataSource
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.time.Instant
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

@Testcontainers
class JpaUserRepositoryIntegrationTest {
    private lateinit var entityManagerFactory: EntityManagerFactory
    private lateinit var repository: JpaUserRepository

    @BeforeTest
    fun setUp() {
        Flyway
            .configure()
            .dataSource(postgres.jdbcUrl, postgres.username, postgres.password)
            .locations("classpath:db/migration/identity")
            .load()
            .migrate()

        val dataSource =
            PGSimpleDataSource().apply {
                setURL(postgres.jdbcUrl)
                user = postgres.username
                password = postgres.password
            }

        entityManagerFactory =
            Persistence.createEntityManagerFactory(
                "mediahub",
                mapOf("jakarta.persistence.nonJtaDataSource" to dataSource),
            )
        repository = JpaUserRepository(entityManagerFactory)
    }

    @AfterTest
    fun tearDown() {
        entityManagerFactory.close()
    }

    @Test
    fun `create persists user that can be found by id and email`(): Unit =
        runBlocking {
            val user =
                User(
                    id = UUID.fromString("b6502958-52d3-4a81-a75e-f44f1f7bd0a5"),
                    email = "jpa@example.com",
                    displayName = "JPA user",
                    passwordHash = "bcrypt_hash",
                    createdAt = Instant.parse("2026-10-22T10:00:00Z"),
                )

            assertEquals(user, repository.create(user))
            assertEquals(user, repository.findById(user.id))
            assertEquals(user, repository.findByEmail(user.email))
            assertNull(repository.findByEmail("missing@example.com"))
        }

    @Test
    fun `create maps unique email constraint to repository conflict`(): Unit =
        runBlocking {
            val first =
                User(
                    id = UUID.randomUUID(),
                    email = "duplicate@example.com",
                    displayName = "First user",
                    passwordHash = "bcrypt_hash",
                    createdAt = Instant.parse("2026-10-22T10:00:00Z"),
                )
            val second = first.copy(id = UUID.randomUUID(), displayName = "Second user")

            repository.create(first)
            assertFailsWith<UserEmailConflictException> {
                repository.create(second)
            }
        }

    private companion object {
        @Container
        @JvmStatic
        val postgres = PostgreSQLContainer(System.getenv("TEST_POSTGRES_IMAGE") ?: "postgres:17.11-alpine3.24")
    }
}
