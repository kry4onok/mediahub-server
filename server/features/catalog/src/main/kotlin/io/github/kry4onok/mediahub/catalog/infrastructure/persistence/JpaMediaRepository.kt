package io.github.kry4onok.mediahub.catalog.infrastructure.persistence

import io.github.kry4onok.mediahub.catalog.domain.MediaItem
import io.github.kry4onok.mediahub.catalog.domain.MediaProvider
import io.github.kry4onok.mediahub.catalog.domain.MediaType
import io.github.kry4onok.mediahub.catalog.port.MediaExternalReferenceConflictException
import io.github.kry4onok.mediahub.catalog.port.MediaRepository
import jakarta.persistence.EntityManager
import jakarta.persistence.EntityManagerFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.hibernate.exception.ConstraintViolationException
import java.util.UUID

class JpaMediaRepository(
    private val entityManagerFactory: EntityManagerFactory,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(10),
) : MediaRepository {
    override suspend fun findById(id: UUID): MediaItem? =
        dbQuery { entityManager ->
            entityManager.find(MediaItemEntity::class.java, id)?.toDomain()?.let { entityManager.withRatings(listOf(it)).single() }
        }

    override suspend fun findByExternalReference(
        provider: MediaProvider,
        externalId: String,
    ): MediaItem? =
        dbQuery { entityManager ->
            entityManager
                .createQuery(
                    """
                    select media from MediaItemEntity media
                    where media.provider = :provider and media.externalId = :externalId
                    """.trimIndent(),
                    MediaItemEntity::class.java,
                ).setParameter("provider", provider)
                .setParameter("externalId", externalId)
                .resultList
                .singleOrNull()
                ?.toDomain()
                ?.let { entityManager.withRatings(listOf(it)).single() }
        }

    override suspend fun create(item: MediaItem): MediaItem =
        try {
            dbQuery { entityManager ->
                entityManager.persist(MediaItemEntity.fromDomain(item))
                item
            }
        } catch (cause: Throwable) {
            if (cause.isExternalReferenceConflict()) {
                throw MediaExternalReferenceConflictException(cause)
            }
            throw cause
        }

    override suspend fun search(
        type: MediaType?,
        query: String?,
        limit: Int,
        offset: Int,
    ): List<MediaItem> =
        dbQuery { entityManager ->
            val conditions =
                buildList {
                    if (type != null) add("media.type = :type")
                    if (query != null) add("lower(media.title) like :query")
                }
            val whereClause =
                conditions
                    .takeIf { it.isNotEmpty() }
                    ?.joinToString(prefix = " where ", separator = " and ")
                    .orEmpty()

            entityManager
                .createQuery(
                    "select media from MediaItemEntity media$whereClause order by lower(media.title), media.id",
                    MediaItemEntity::class.java,
                ).apply {
                    if (type != null) setParameter("type", type)
                    if (query != null) setParameter("query", "%${query.lowercase()}%")
                    firstResult = offset
                    maxResults = limit
                }.resultList
                .map(MediaItemEntity::toDomain)
                .let { entityManager.withRatings(it) }
        }

    private suspend fun <T> dbQuery(block: (EntityManager) -> T): T =
        withContext(dispatcher) {
            entityManagerFactory.inTransaction(block)
        }
}

private fun Throwable.isExternalReferenceConflict(): Boolean =
    generateSequence(this) { it.cause }
        .filterIsInstance<ConstraintViolationException>()
        .any { violation ->
            violation.constraintName == "uq_catalog_media_provider_external_id"
        }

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

private fun EntityManager.withRatings(items: List<MediaItem>): List<MediaItem> {
    if (items.isEmpty()) return items
    val rows =
        createNativeQuery(
            """
            SELECT media.id, count(rating.rating), avg(rating.rating)
            FROM catalog.media_items media
            LEFT JOIN catalog.rating_contributions rating
                ON rating.media_id = media.id AND NOT rating.deleted AND rating.rating IS NOT NULL
            WHERE media.id IN (:ids)
            GROUP BY media.id
            """.trimIndent(),
        ).setParameter("ids", items.map { it.id }).resultList
    val ratings =
        rows.associate { value ->
            val row = value as Array<*>
            (row[0] as UUID) to ((row[2] as Number?)?.toDouble() to (row[1] as Number).toLong())
        }
    return items.map { item ->
        val (average, count) = ratings.getValue(item.id)
        item.copy(communityRating = average, ratingsCount = count)
    }
}
