package io.github.kry4onok.mediahub.catalog.infrastructure.persistence

import io.github.kry4onok.mediahub.catalog.domain.RatingContribution
import io.github.kry4onok.mediahub.catalog.port.RatingProjection
import jakarta.persistence.EntityManagerFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

class JpaRatingProjection(
    private val factory: EntityManagerFactory,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(10),
) : RatingProjection {
    override suspend fun apply(contribution: RatingContribution): Unit =
        withContext(dispatcher) {
            val manager = factory.createEntityManager()
            val transaction = manager.transaction
            try {
                transaction.begin()
                manager
                    .createNativeQuery(
                        """
                        INSERT INTO catalog.rating_contributions AS stored
                            (entry_id, media_id, aggregate_version, rating, deleted)
                        VALUES (:entryId, :mediaId, :version, :rating, :deleted)
                        ON CONFLICT (entry_id) DO UPDATE SET
                            aggregate_version = EXCLUDED.aggregate_version,
                            rating = EXCLUDED.rating, deleted = EXCLUDED.deleted
                        WHERE stored.media_id = EXCLUDED.media_id AND stored.aggregate_version < EXCLUDED.aggregate_version
                        """.trimIndent(),
                    ).setParameter("entryId", contribution.entryId)
                    .setParameter("mediaId", contribution.mediaId)
                    .setParameter("version", contribution.version)
                    .setParameter("rating", contribution.rating)
                    .setParameter("deleted", contribution.deleted)
                    .executeUpdate()
                val storedMedia =
                    manager
                        .createNativeQuery("SELECT media_id FROM catalog.rating_contributions WHERE entry_id = :id", UUID::class.java)
                        .setParameter("id", contribution.entryId)
                        .singleResult
                require(storedMedia == contribution.mediaId) { "A library entry cannot change its media reference" }
                transaction.commit()
            } catch (cause: Throwable) {
                if (transaction.isActive) {
                    try {
                        transaction.rollback()
                    } catch (rollback: Throwable) {
                        cause.addSuppressed(rollback)
                    }
                }
                throw cause
            } finally {
                manager.close()
            }
        }
}
