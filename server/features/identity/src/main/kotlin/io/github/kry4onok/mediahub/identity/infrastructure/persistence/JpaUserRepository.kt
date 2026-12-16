package io.github.kry4onok.mediahub.identity.infrastructure.persistence

import io.github.kry4onok.mediahub.identity.domain.User
import io.github.kry4onok.mediahub.identity.port.UserEmailConflictException
import io.github.kry4onok.mediahub.identity.port.UserRepository
import jakarta.persistence.EntityManager
import jakarta.persistence.EntityManagerFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.hibernate.exception.ConstraintViolationException
import java.util.UUID

class JpaUserRepository(
    private val entityManagerFactory: EntityManagerFactory,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(10),
) : UserRepository {
    override suspend fun findByEmail(email: String): User? =
        dbQuery { entityManager ->
            entityManager
                .createQuery(
                    "select user from UserEntity user where user.email = :email",
                    UserEntity::class.java,
                ).setParameter("email", email)
                .resultList
                .singleOrNull()
                ?.toDomain()
        }

    override suspend fun findById(id: UUID): User? =
        dbQuery { entityManager ->
            entityManager.find(UserEntity::class.java, id)?.toDomain()
        }

    override suspend fun create(user: User): User =
        try {
            dbQuery { entityManager ->
                entityManager.persist(UserEntity.fromDomain(user))
                user
            }
        } catch (cause: Throwable) {
            if (cause.isEmailConflict()) {
                throw UserEmailConflictException(cause)
            }
            throw cause
        }

    override suspend fun updateDisplayName(
        id: UUID,
        displayName: String,
    ): User? =
        dbQuery { entityManager ->
            val entity =
                entityManager.find(UserEntity::class.java, id)
                    ?: return@dbQuery null
            entity.displayName = displayName
            entityManager.flush()
            entity.toDomain()
        }

    private suspend fun <T> dbQuery(block: (EntityManager) -> T): T =
        withContext(dispatcher) {
            entityManagerFactory.inTransaction(block)
        }
}

private fun Throwable.isEmailConflict(): Boolean =
    generateSequence(this) { it.cause }
        .filterIsInstance<ConstraintViolationException>()
        .any { violation -> violation.constraintName == "identity_users_email_unique" }

private fun <T> EntityManagerFactory.inTransaction(block: (EntityManager) -> T): T {
    val entityManager = createEntityManager()
    val transaction = entityManager.transaction

    return try {
        transaction.begin()
        val result = block(entityManager)
        transaction.commit()
        result
    } catch (cause: Throwable) {
        if (transaction.isActive) {
            try {
                transaction.rollback()
            } catch (rollbackFailure: Throwable) {
                cause.addSuppressed(rollbackFailure)
            }
        }
        throw cause
    } finally {
        entityManager.close()
    }
}
