package io.github.kry4onok.mediahub.library.infrastructure.persistence

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.sql.Connection
import java.util.UUID
import javax.sql.DataSource

data class OutboxMessage(
    val id: UUID,
    val aggregateId: UUID,
    val payload: String,
    val claimToken: UUID,
)

class JdbcOutboxStore(
    private val source: DataSource,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(10),
) {
    suspend fun claim(leaseMillis: Long = 30_000): OutboxMessage? =
        transaction { connection ->
            require(leaseMillis > 0)
            val token = UUID.randomUUID()
            connection
                .prepareStatement(
                    """
                    WITH candidate AS (
                        SELECT id FROM library.outbox
                        WHERE published_at IS NULL AND (claimed_until IS NULL OR claimed_until < clock_timestamp())
                        ORDER BY created_at, id LIMIT 1 FOR UPDATE SKIP LOCKED
                    )
                    UPDATE library.outbox event
                    SET claim_token = ?, claimed_until = clock_timestamp() + ? * interval '1 millisecond', attempts = attempts + 1
                    FROM candidate WHERE event.id = candidate.id
                    RETURNING event.id, event.aggregate_id, event.payload
                    """.trimIndent(),
                ).use { statement ->
                    statement.setObject(1, token)
                    statement.setLong(2, leaseMillis)
                    statement.executeQuery().use { result ->
                        if (!result.next()) {
                            null
                        } else {
                            OutboxMessage(
                                result.getObject(1, UUID::class.java),
                                result.getObject(2, UUID::class.java),
                                result.getString(3),
                                token,
                            )
                        }
                    }
                }
        }

    suspend fun markPublished(
        id: UUID,
        claimToken: UUID,
    ): Boolean =
        transaction { connection ->
            connection
                .prepareStatement(
                    "UPDATE library.outbox SET published_at = clock_timestamp(), claimed_until = NULL, claim_token = NULL WHERE id = ? AND claim_token = ? AND published_at IS NULL",
                ).use { statement ->
                    statement.setObject(1, id)
                    statement.setObject(2, claimToken)
                    statement.executeUpdate() == 1
                }
        }

    suspend fun retryLater(
        id: UUID,
        claimToken: UUID,
    ): Unit =
        transaction { connection ->
            connection
                .prepareStatement(
                    "UPDATE library.outbox SET claimed_until = clock_timestamp() + interval '1 second' WHERE id = ? AND claim_token = ? AND published_at IS NULL",
                ).use { statement ->
                    statement.setObject(1, id)
                    statement.setObject(2, claimToken)
                    statement.executeUpdate()
                }
            Unit
        }

    suspend fun prunePublished(): Int =
        transaction { connection ->
            connection.createStatement().use { statement ->
                statement.executeUpdate(
                    "DELETE FROM library.outbox WHERE id IN (SELECT id FROM library.outbox WHERE published_at < now() - interval '7 days' LIMIT 1000)",
                )
            }
        }

    private suspend fun <T> transaction(block: (Connection) -> T): T =
        withContext(dispatcher) {
            source.connection.use { connection ->
                connection.autoCommit = false
                try {
                    val result = block(connection)
                    connection.commit()
                    result
                } catch (cause: Throwable) {
                    try {
                        connection.rollback()
                    } catch (rollback: Throwable) {
                        cause.addSuppressed(rollback)
                    }
                    throw cause
                }
            }
        }
}
