package su.nnedition.kord.dao.sharing

import java.sql.Connection
import java.sql.Timestamp
import java.sql.Types
import java.time.Instant
import javax.sql.DataSource
import su.nnedition.kord.dao.writeTransaction
import su.nnedition.kord.domain.sharing.ShareRecord
import su.nnedition.kord.repository.sharing.CatalogShareRepository

class CatalogShareDao(private val dataSource: DataSource) : CatalogShareRepository {
    override fun create(
        ownerId: Long,
        trackIds: List<Long>,
        description: String?,
        expiresAt: Instant?,
        tokenHash: String,
    ): ShareRecord {
        val now = Instant.now()
        return dataSource.writeTransaction { connection ->
            val id = connection.prepareStatement(
                "INSERT INTO shared_link (owner_id, token_hash, description, created_at, expires_at, visit_count) " +
                    "VALUES (?, ?, ?, ?, ?, 0)",
                arrayOf("id"),
            ).use { statement ->
                statement.setLong(1, ownerId)
                statement.setString(2, tokenHash)
                statement.setString(3, description)
                statement.setTimestamp(4, Timestamp.from(now))
                statement.setTimestamp(5, expiresAt?.let(Timestamp::from))
                statement.executeUpdate()
                statement.generatedKeys.use { keys -> check(keys.next()); keys.getLong(1) }
            }
            connection.prepareStatement(
                "INSERT INTO shared_link_track (share_id, position, track_id) VALUES (?, ?, ?)",
            ).use { statement ->
                trackIds.forEachIndexed { position, trackId ->
                    statement.setLong(1, id)
                    statement.setInt(2, position)
                    statement.setLong(3, trackId)
                    statement.addBatch()
                }
                statement.executeBatch()
            }
            checkNotNull(get(connection, id, ownerId))
        }
    }

    override fun list(ownerId: Long): List<ShareRecord> = dataSource.connection.use { connection ->
        connection.prepareStatement("SELECT id FROM shared_link WHERE owner_id = ? ORDER BY created_at DESC, id DESC").use { statement ->
            statement.setLong(1, ownerId)
            statement.executeQuery().use { rows ->
                buildList { while (rows.next()) get(connection, rows.getLong(1), ownerId)?.let(::add) }
            }
        }
    }

    override fun get(ownerId: Long, shareId: Long): ShareRecord? = dataSource.connection.use { get(it, shareId, ownerId) }

    override fun update(ownerId: Long, shareId: Long, description: String?, expiresAt: Instant?): Boolean {
        return dataSource.connection.use { connection ->
            connection.prepareStatement(
                "UPDATE shared_link SET description = ?, expires_at = ? WHERE id = ? AND owner_id = ?",
            ).use { statement ->
                statement.setString(1, description)
                statement.setTimestamp(2, expiresAt?.let(Timestamp::from))
                statement.setLong(3, shareId)
                statement.setLong(4, ownerId)
                statement.executeUpdate() == 1
            }
        }
    }

    override fun delete(ownerId: Long, shareId: Long): Boolean = dataSource.connection.use { connection ->
        connection.prepareStatement("DELETE FROM shared_link WHERE id = ? AND owner_id = ?").use { statement ->
            statement.setLong(1, shareId)
            statement.setLong(2, ownerId)
            statement.executeUpdate() == 1
        }
    }

    override fun active(tokenHash: String, trackId: Long?): Boolean = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "SELECT 1 FROM shared_link s WHERE token_hash = ? AND (expires_at IS NULL OR expires_at > ?)" +
                if (trackId == null) "" else " AND EXISTS (SELECT 1 FROM shared_link_track t WHERE t.share_id=s.id AND t.track_id=?)",
        ).use { statement ->
            statement.setString(1, tokenHash)
            statement.setTimestamp(2, Timestamp.from(Instant.now()))
            if (trackId != null) statement.setLong(3, trackId)
            statement.executeQuery().use { it.next() }
        }
    }

    override fun visit(tokenHash: String): ShareRecord? = dataSource.connection.use { connection ->
        val now = Timestamp.from(Instant.now())
        val id = connection.prepareStatement(
            "UPDATE shared_link SET visit_count = visit_count + 1, last_visited_at = ? " +
                "WHERE token_hash = ? AND (expires_at IS NULL OR expires_at > ?)",
        ).use { statement ->
            statement.setTimestamp(1, now)
            statement.setString(2, tokenHash)
            statement.setTimestamp(3, now)
            if (statement.executeUpdate() == 0) null else {
                connection.prepareStatement("SELECT id FROM shared_link WHERE token_hash = ?").use { lookup ->
                    lookup.setString(1, tokenHash)
                    lookup.executeQuery().use { rows -> if (rows.next()) rows.getLong(1) else null }
                }
            }
        } ?: return@use null
        get(connection, id, null)
    }

    private fun get(connection: Connection, shareId: Long, ownerId: Long?): ShareRecord? {
        val owner = connection.prepareStatement(
            "SELECT owner_id, description, created_at, expires_at, visit_count, last_visited_at " +
                "FROM shared_link WHERE id = ? AND (? IS NULL OR owner_id = ?)",
        ).use { statement ->
            statement.setLong(1, shareId)
            if (ownerId == null) {
                statement.setNull(2, Types.BIGINT)
                statement.setNull(3, Types.BIGINT)
            } else {
                statement.setLong(2, ownerId)
                statement.setLong(3, ownerId)
            }
            statement.executeQuery().use { rows ->
                if (!rows.next()) null else ShareRecord(
                    shareId, rows.getLong("owner_id"), rows.getString("description"),
                    rows.getTimestamp("created_at").toInstant(), rows.getTimestamp("expires_at")?.toInstant(),
                    rows.getLong("visit_count"), rows.getTimestamp("last_visited_at")?.toInstant(), emptyList(),
                )
            }
        } ?: return null
        val tracks = connection.prepareStatement(
            "SELECT track_id FROM shared_link_track WHERE share_id = ? ORDER BY position",
        ).use { statement ->
            statement.setLong(1, shareId)
            statement.executeQuery().use { rows -> buildList { while (rows.next()) add(rows.getLong(1)) } }
        }
        return owner.copy(trackIds = tracks)
    }
}
