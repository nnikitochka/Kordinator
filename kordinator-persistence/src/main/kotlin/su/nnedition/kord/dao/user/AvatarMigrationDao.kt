package su.nnedition.kord.dao.user

import java.sql.Connection
import java.sql.Timestamp
import java.time.Instant
import javax.sql.DataSource
import su.nnedition.kord.dao.writeTransaction
import su.nnedition.kord.domain.user.LegacyAvatar
import su.nnedition.kord.repository.user.AvatarMigrationRepository

class AvatarMigrationDao(
    private val coreDataSource: DataSource,
    private val accountDataSource: DataSource,
) : AvatarMigrationRepository {
    override fun migrate(migrationId: String, apply: (Map<String, Long>, List<LegacyAvatar>) -> Boolean) {
        accountDataSource.writeTransaction { connection ->
            val completed = connection.prepareStatement(
                "SELECT 1 FROM standalone_data_migration WHERE migration_id = ?",
            ).use { statement ->
                statement.setString(1, migrationId)
                statement.executeQuery().use { it.next() }
            }
            if (completed) return@writeTransaction
            val legacyAvatars = coreDataSource.withCatalogConnection(accountDataSource, connection, ::readAvatars)
            if (legacyAvatars != null) {
                val accounts = connection.prepareStatement("SELECT id, username FROM local_user").use { statement ->
                    statement.executeQuery().use { rows -> buildMap { while (rows.next()) put(rows.getString("username"), rows.getLong("id")) } }
                }
                if (!apply(accounts, legacyAvatars)) return@writeTransaction
            }
            recordMigration(connection, migrationId)
        }
    }

    private fun readAvatars(connection: Connection): List<LegacyAvatar>? {
        if (!hasTable(connection, "custom_avatar")) return null
        return connection.prepareStatement("SELECT username, name, mime_type FROM custom_avatar").use { statement ->
            statement.executeQuery().use { rows ->
                buildList {
                    while (rows.next()) add(LegacyAvatar(rows.getString("username"), rows.getString("name"), rows.getString("mime_type")))
                }
            }
        }
    }

    private fun hasTable(connection: Connection, tableName: String): Boolean =
        connection.metaData.getTables(connection.catalog, null, "%", arrayOf("TABLE")).use { rows ->
            while (rows.next()) {
                if (rows.getString("TABLE_NAME").equals(tableName, ignoreCase = true)) return true
            }
            false
        }

    private fun recordMigration(connection: Connection, migrationId: String) {
        connection.prepareStatement(
            "INSERT INTO standalone_data_migration (migration_id, completed_at) VALUES (?, ?)",
        ).use { statement ->
            statement.setString(1, migrationId)
            statement.setTimestamp(2, Timestamp.from(Instant.now()))
            statement.executeUpdate()
        }
    }
}
