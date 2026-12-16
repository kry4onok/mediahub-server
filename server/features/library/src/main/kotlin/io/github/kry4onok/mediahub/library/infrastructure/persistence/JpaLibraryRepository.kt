package io.github.kry4onok.mediahub.library.infrastructure.persistence

import io.github.kry4onok.mediahub.contracts.LibraryEntryChanged
import io.github.kry4onok.mediahub.contracts.eventJson
import io.github.kry4onok.mediahub.library.domain.LibraryEntry
import io.github.kry4onok.mediahub.library.domain.LibraryStatus
import io.github.kry4onok.mediahub.library.port.LibraryConcurrentModificationException
import io.github.kry4onok.mediahub.library.port.LibraryEntryConflictException
import io.github.kry4onok.mediahub.library.port.LibraryRepository
import jakarta.persistence.EntityManager
import jakarta.persistence.EntityManagerFactory
import jakarta.persistence.OptimisticLockException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import org.hibernate.exception.ConstraintViolationException
import java.time.Instant
import java.util.UUID

class JpaLibraryRepository(
    private val entityManagerFactory: EntityManagerFactory,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(10),
) : LibraryRepository {
    override suspend fun findByIdForUser(
        id: UUID,
        userId: UUID,
    ): LibraryEntry? =
        dbQuery { entityManager ->
            entityManager
                .find(LibraryEntryEntity::class.java, id)
                ?.takeIf { it.userId == userId }
                ?.toDomain()
        }

    override suspend fun findByUserAndMedia(
        userId: UUID,
        mediaId: UUID,
    ): LibraryEntry? =
        dbQuery { entityManager ->
            entityManager
                .createQuery(
                    """
                    select item from LibraryEntryEntity item
                    where item.userId = :userId and item.mediaId = :mediaId
                    """.trimIndent(),
                    LibraryEntryEntity::class.java,
                ).setParameter("userId", userId)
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
    ): List<LibraryEntry> =
        dbQuery { entityManager ->
            val conditions =
                buildList {
                    add("item.userId = :userId")
                    if (status != null) add("item.status = :status")
                    if (minimumRating != null) add("item.rating >= :minimumRating")
                }
            val whereClause = conditions.joinToString(prefix = " where ", separator = " and ")

            entityManager
                .createQuery(
                    "select item from LibraryEntryEntity item$whereClause order by item.updatedAt desc, item.id",
                    LibraryEntryEntity::class.java,
                ).apply {
                    setParameter("userId", userId)
                    if (status != null) setParameter("status", status)
                    if (minimumRating != null) setParameter("minimumRating", minimumRating)
                    firstResult = offset
                    maxResults = limit
                }.resultList
                .map(LibraryEntryEntity::toDomain)
        }

    override suspend fun create(entry: LibraryEntry): LibraryEntry =
        try {
            dbQuery { entityManager ->
                val entity = LibraryEntryEntity.fromDomain(entry)
                entityManager.persist(entity)
                entityManager.flush()
                val persisted = entity.toDomain()
                entityManager.appendOutbox(persisted, deleted = false)
                persisted
            }
        } catch (cause: Throwable) {
            if (cause.isLibraryEntryConflict()) {
                throw LibraryEntryConflictException(cause)
            }
            throw cause
        }

    override suspend fun update(entry: LibraryEntry): LibraryEntry =
        try {
            dbQuery { entityManager ->
                val entity =
                    entityManager.find(LibraryEntryEntity::class.java, entry.id)
                        ?: throw LibraryConcurrentModificationException()
                if (entity.userId != entry.userId || entity.version != entry.version) {
                    throw LibraryConcurrentModificationException()
                }

                entity.status = entry.status
                entity.progress = entry.progress
                entity.rating = entry.rating
                entity.updatedAt = entry.updatedAt
                entityManager.flush()
                val persisted = entity.toDomain()
                entityManager.appendOutbox(persisted, deleted = false)
                persisted
            }
        } catch (cause: OptimisticLockException) {
            throw LibraryConcurrentModificationException(cause)
        }

    override suspend fun delete(
        id: UUID,
        userId: UUID,
    ): Boolean =
        try {
            dbQuery { entityManager ->
                val entity =
                    entityManager
                        .find(LibraryEntryEntity::class.java, id)
                        ?.takeIf { it.userId == userId }
                        ?: return@dbQuery false
                entityManager.remove(entity)
                entityManager.flush()
                entityManager.appendOutbox(entity.toDomain().copy(version = entity.version + 1), deleted = true)
                true
            }
        } catch (cause: OptimisticLockException) {
            throw LibraryConcurrentModificationException(cause)
        }

    private suspend fun <T> dbQuery(block: (EntityManager) -> T): T =
        withContext(dispatcher) {
            entityManagerFactory.inTransaction(block)
        }
}

private fun Throwable.isLibraryEntryConflict(): Boolean =
    generateSequence(this) { it.cause }
        .filterIsInstance<ConstraintViolationException>()
        .any { violation -> violation.constraintName == "uq_library_user_media" }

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

private fun EntityManager.appendOutbox(
    entry: LibraryEntry,
    deleted: Boolean,
) {
    val eventId = UUID.randomUUID()
    val event =
        LibraryEntryChanged(
            schemaVersion = 1,
            eventId = eventId.toString(),
            entryId = entry.id.toString(),
            mediaId = entry.mediaId.toString(),
            aggregateVersion = entry.version,
            rating = entry.rating,
            deleted = deleted,
            occurredAt = Instant.now().toString(),
        )
    createNativeQuery(
        "INSERT INTO library.outbox (id, aggregate_id, aggregate_version, payload) VALUES (:id, :aggregateId, :version, CAST(:payload AS jsonb))",
    ).setParameter("id", eventId)
        .setParameter("aggregateId", entry.id)
        .setParameter("version", entry.version)
        .setParameter("payload", eventJson.encodeToString(event))
        .executeUpdate()
}
