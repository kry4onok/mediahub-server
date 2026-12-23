package io.github.kry4onok.mediahub.library.infrastructure.persistence

import io.github.kry4onok.mediahub.library.domain.Favorite
import io.github.kry4onok.mediahub.library.port.FavoriteRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.sql.Connection
import java.sql.ResultSet
import java.sql.Timestamp
import java.util.UUID
import javax.sql.DataSource

class JdbcFavoriteRepository(
    private val source: DataSource,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(10),
) : FavoriteRepository {
    override suspend fun find(
        userId: UUID,
        mediaId: UUID,
    ): Favorite? =
        transaction { connection ->
            connection
                .prepareStatement(
                    "SELECT user_id, media_id, created_at FROM library.favorites WHERE user_id = ? AND media_id = ?",
                ).use {
                    it.setObject(1, userId)
                    it.setObject(2, mediaId)
                    it.executeQuery().use { rows -> if (rows.next()) rows.favorite() else null }
                }
        }

    override suspend fun put(favorite: Favorite): Favorite =
        transaction { connection ->
            connection
                .prepareStatement(
                    """
                    INSERT INTO library.favorites AS existing (user_id, media_id, created_at) VALUES (?, ?, ?)
                    ON CONFLICT (user_id, media_id) DO UPDATE SET created_at = existing.created_at
                    RETURNING user_id, media_id, created_at
                    """.trimIndent(),
                ).use {
                    it.setObject(1, favorite.userId)
                    it.setObject(2, favorite.mediaId)
                    it.setTimestamp(3, Timestamp.from(favorite.createdAt))
                    it.executeQuery().use { rows ->
                        check(rows.next())
                        rows.favorite()
                    }
                }
        }

    override suspend fun remove(
        userId: UUID,
        mediaId: UUID,
    ) {
        transaction { connection ->
            connection.prepareStatement("DELETE FROM library.favorites WHERE user_id = ? AND media_id = ?").use {
                it.setObject(1, userId)
                it.setObject(2, mediaId)
                it.executeUpdate()
            }
        }
    }

    override suspend fun list(
        userId: UUID,
        limit: Int,
        offset: Int,
    ): List<Favorite> =
        transaction { connection ->
            connection
                .prepareStatement(
                    """
                    SELECT user_id, media_id, created_at FROM library.favorites WHERE user_id = ?
                    ORDER BY created_at DESC, media_id LIMIT ? OFFSET ?
                    """.trimIndent(),
                ).use {
                    it.setObject(1, userId)
                    it.setInt(2, limit)
                    it.setInt(3, offset)
                    it.executeQuery().use { rows -> buildList { while (rows.next()) add(rows.favorite()) } }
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
                } catch (failure: Throwable) {
                    try {
                        connection.rollback()
                    } catch (rollback: Throwable) {
                        failure.addSuppressed(rollback)
                    }
                    throw failure
                }
            }
        }
}

private fun ResultSet.favorite() =
    Favorite(
        getObject("user_id", UUID::class.java),
        getObject("media_id", UUID::class.java),
        getTimestamp("created_at").toInstant(),
    )
