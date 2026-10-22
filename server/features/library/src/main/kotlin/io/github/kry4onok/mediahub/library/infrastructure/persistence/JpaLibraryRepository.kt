package io.github.kry4onok.mediahub.library.infrastructure.persistence

import io.github.kry4onok.mediahub.library.domain.LibraryEntry
import io.github.kry4onok.mediahub.library.domain.LibraryStatus
import io.github.kry4onok.mediahub.library.port.LibraryConcurrentModificationException
import io.github.kry4onok.mediahub.library.port.LibraryEntryConflictException
import io.github.kry4onok.mediahub.library.port.LibraryRepository
import jakarta.persistence.EntityManager
import jakarta.persistence.EntityManagerFactory
import jakarta.persistence.OptimisticLockException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.hibernate.exception.ConstraintViolationException
import java.util.UUID

class JpaLibraryRepository(
    private val entityManagerFactory: EntityManagerFactory,
) : LibraryRepository {

    override suspend fun findByIdForUser(id: UUID, userId: UUID): LibraryEntry? =
        dbQuery { entityManager ->
            entityManager.find(LibraryEntryEntity::class.java, id)
                ?.takeIf { it.userId == userId }
                ?.toDomain()
        }

    override suspend fun findByUserAndMedia(userId: UUID, mediaId: UUID): LibraryEntry? =
        dbQuery { entityManager ->
            entityManager.createQuery(
                """
                select item from LibraryEntryEntity item
                where item.userId = :userId and item.mediaId = :mediaId
                """.trimIndent(),
                LibraryEntryEntity::class.java,
            )
                .setParameter("userId", userId)
                .setParameter("mediaId", mediaId)
                .resultList
                .singleOrNull()
                ?.toDomain()
        }

    override suspend fun findAllForUser(
        userId: UUID,
        status: LibraryStatus?,
        minimumRating: Int?,
        limit: Int,
        offset: Int,
    ): List<LibraryEntry> = dbQuery { entityManager ->
        val conditions = buildList {
            add("item.userId = :userId")
            if (status != null) add("item.status = :status")
            if (minimumRating != null) add("item.rating >= :minimumRating")
        }
        val whereClause = conditions.joinToString(prefix = " where ", separator = " and ")

        entityManager.createQuery(
            "select item from LibraryEntryEntity item$whereClause order by item.updatedAt desc, item.id",
            LibraryEntryEntity::class.java,
        ).apply {
            setParameter("userId", userId)
            if (status != null) setParameter("status", status)
            if (minimumRating != null) setParameter("minimumRating", minimumRating)
            firstResult = offset
            maxResults = limit
        }.resultList.map(LibraryEntryEntity::toDomain)
    }

    override suspend fun create(entry: LibraryEntry): LibraryEntry = try {
        dbQuery { entityManager ->
            val entity = LibraryEntryEntity.fromDomain(entry)
            entityManager.persist(entity)
            entityManager.flush()
            entity.toDomain()
        }
    } catch (cause: Throwable) {
        if (cause.isLibraryEntryConflict()) {
            throw LibraryEntryConflictException(cause)
        }
        throw cause
    }

    override suspend fun update(entry: LibraryEntry): LibraryEntry = try {
        dbQuery { entityManager ->
            val entity = entityManager.find(LibraryEntryEntity::class.java, entry.id)
                ?: throw LibraryConcurrentModificationException()
            if (entity.userId != entry.userId || entity.version != entry.version) {
                throw LibraryConcurrentModificationException()
            }

            entity.status = entry.status
            entity.progress = entry.progress
            entity.rating = entry.rating
            entity.updatedAt = entry.updatedAt
            entityManager.flush()
            entity.toDomain()
        }
    } catch (cause: OptimisticLockException) {
        throw LibraryConcurrentModificationException(cause)
    }

    override suspend fun delete(id: UUID, userId: UUID): Boolean = dbQuery { entityManager ->
        val entity = entityManager.find(LibraryEntryEntity::class.java, id)
            ?.takeIf { it.userId == userId }
            ?: return@dbQuery false
        entityManager.remove(entity)
        true
    }

    private suspend fun <T> dbQuery(block: (EntityManager) -> T): T =
        withContext(Dispatchers.IO) {
            entityManagerFactory.inTransaction(block)
        }
}

private fun Throwable.isLibraryEntryConflict(): Boolean =
    generateSequence(this) { it.cause }
        .filterIsInstance<ConstraintViolationException>()
        .any { violation -> violation.constraintName == "uq_library_user_media" }

private fun <T> EntityManagerFactory.inTransaction(
    block: (EntityManager) -> T,
): T {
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
