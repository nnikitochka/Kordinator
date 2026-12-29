package su.nnedition.kord.dao.auth

import java.sql.Timestamp
import java.time.Instant
import javax.sql.DataSource
import su.nnedition.kord.dao.writeTransaction
import su.nnedition.kord.domain.user.ClientPlayer
import su.nnedition.kord.domain.user.PlayerInfo
import su.nnedition.kord.repository.auth.ClientPlayerRepository

class ClientPlayerDao(private val source: DataSource) : ClientPlayerRepository {
    override fun register(id: String, create: Boolean, user: Long, binding: String, info: PlayerInfo, now: Instant): Boolean {
        val sql = if (create) {
            "INSERT INTO client_player(client,client_version,platform,device,session_hash,last_seen_at,id,user_id,created_at) " +
                "VALUES(?,?,?,?,?,?,?,?,?)"
        } else {
            "UPDATE client_player SET client=?,client_version=?,platform=?,device=?,session_hash=?,last_seen_at=? " +
                "WHERE id=? AND user_id=? AND enabled=TRUE"
        }
        return source.writeTransaction { connection ->
            connection.prepareStatement(sql).use { stmt ->
                stmt.setString(1, info.client)
                stmt.setString(2, info.version)
                stmt.setString(3, info.platform)
                stmt.setString(4, info.device)
                stmt.setString(5, binding)
                stmt.setTimestamp(6, Timestamp.from(now))
                stmt.setString(7, id)
                stmt.setLong(8, user)
                if (create) stmt.setTimestamp(9, Timestamp.from(now))
                stmt.executeUpdate() == 1
            }
        }
    }

    override fun accepts(id: String, user: Long, binding: String, now: Instant): Boolean = source.connection.use { connection ->
        val seen = connection.prepareStatement(
            "SELECT last_seen_at FROM client_player WHERE id=? AND user_id=? AND session_hash=? AND enabled=TRUE",
        ).use { stmt ->
            stmt.setString(1, id)
            stmt.setLong(2, user)
            stmt.setString(3, binding)
            stmt.executeQuery().use { if (it.next()) it.getTimestamp(1).toInstant() else return false }
        }
        if (seen.plusSeconds(60) <= now) {
            connection.prepareStatement("UPDATE client_player SET last_seen_at=? WHERE id=? AND session_hash=?").use {
                it.setTimestamp(1, Timestamp.from(now))
                it.setString(2, id)
                it.setString(3, binding)
                it.executeUpdate()
            }
        }
        true
    }

    override fun list(user: Long?, now: Instant): List<ClientPlayer> = source.connection.use { connection ->
        val sql = "SELECT p.*,u.username,s.user_id AS active_user FROM client_player p " +
            "JOIN local_user u ON u.id=p.user_id LEFT JOIN user_session s ON s.token_hash=p.session_hash " +
            "AND s.user_id=p.user_id AND s.expires_at>? AND u.enabled=TRUE " +
            (if (user == null) "" else "WHERE p.user_id=? ") + "ORDER BY p.last_seen_at DESC,p.id"
        connection.prepareStatement(sql).use { stmt ->
            stmt.setTimestamp(1, Timestamp.from(now))
            if (user != null) stmt.setLong(2, user)
            stmt.executeQuery().use { rows ->
                buildList {
                    while (rows.next()) add(ClientPlayer(
                        rows.getString("id"), rows.getLong("user_id"), rows.getString("username"),
                        PlayerInfo(rows.getString("client"), rows.getString("client_version"),
                            rows.getString("platform"), rows.getString("device")),
                        rows.getTimestamp("created_at").toInstant(), rows.getTimestamp("last_seen_at").toInstant(),
                        rows.getBoolean("enabled"), rows.getObject("active_user") != null,
                    ))
                }
            }
        }
    }

    override fun remove(id: String, user: Long) = source.writeTransaction { connection ->
        connection.prepareStatement("DELETE FROM client_player WHERE id=? AND user_id=? AND enabled=TRUE").use {
            it.setString(1, id)
            it.setLong(2, user)
            it.executeUpdate() == 1
        }
    }

    override fun enable(id: String, enabled: Boolean) = source.writeTransaction { connection ->
        connection.prepareStatement("UPDATE client_player SET enabled=? WHERE id=?").use {
            it.setBoolean(1, enabled)
            it.setString(2, id)
            it.executeUpdate() == 1
        }
    }
}
