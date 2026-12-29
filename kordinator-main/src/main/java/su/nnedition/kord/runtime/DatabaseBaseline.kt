package su.nnedition.kord.runtime

import java.sql.Connection
import java.sql.SQLException
import liquibase.database.Database

/** Проверка до запуска Liquibase, в том числе до создания таблиц журнала. */
internal enum class DatabaseBaseline(
    private val component: String,
    private val previousFile: String,
    private val previousId: String,
    private val requiredColumns: Map<String, String>,
) {
    CATALOG(
        "catalog", "liquibase/11.4/changelog.xml", "link-existing-track-artists",
        mapOf(
            "music_folder" to "id, path",
            "media_file" to "id, release_date, artist_names, album_id",
            "album" to "id, folder_id",
            "artist" to "id, folder_id",
            "media_file_artist" to "track_id, artist_id, performer_order, album_owner",
            "track_lyrics" to "media_file_id",
        ),
    ),
    ACCOUNTS(
        "accounts", "liquibase/standalone/db.changelog-master.xml", "artist-favorites-by-id",
        mapOf(
            "local_user" to "id, username",
            "user_session" to "token_hash, user_id",
            "local_user_library" to "user_id, library_id",
            "initial_setup" to "completed",
            "album_rating" to "user_id, album_id",
            "favorite_album" to "user_id, album_id",
            "favorite_artist" to "user_id, artist_id",
        ),
    );

    val path = "liquibase/baseline/$component-baseline.xml"

    fun changelog(connection: Connection, database: Database): String {
        require(database.shortName in setOf("hsqldb", "postgresql", "mysql", "mariadb")) {
            "Unsupported Kordinator database: ${database.shortName}"
        }
        val tables = connection.metaData.getTables(connection.catalog, connection.schema, "%", arrayOf("TABLE")).use { rows ->
            buildSet { while (rows.next()) add(rows.getString("TABLE_NAME").lowercase()) }
        }
        val history = database.databaseChangeLogTableName
        val state = if (history.lowercase() in tables) readHistory(connection, history) else State.EMPTY
        if (state == State.EMPTY && requiredColumns.keys.none { it in tables }) return path
        val message = "Unsupported or incomplete Kordinator $component schema. " +
            "Back up the database and upgrade to schema 11.4 using Kordinator 466c465 first."
        check(tables.containsAll(requiredColumns.keys)) { message }
        if (state == State.CURRENT) return path
        check(state != State.EMPTY && state != State.INCOMPLETE) { message }
        try {
            connection.createStatement().use { statement ->
                for ((table, columns) in requiredColumns) {
                    statement.executeQuery("SELECT $columns FROM $table WHERE 1 = 0").close()
                }
            }
        } catch (failure: SQLException) {
            throw IllegalStateException(message, failure)
        }
        return when {
            state == State.CATALOG_V4 -> "liquibase/baseline/catalog-players-upgrade.xml"
            state == State.CATALOG_V3 -> "liquibase/baseline/catalog-access-upgrade.xml"
            state == State.CATALOG_V2 -> "liquibase/baseline/catalog-preferences-upgrade.xml"
            this == CATALOG -> "liquibase/baseline/catalog-upgrade.xml"
            else -> path
        }
    }

    private enum class State { EMPTY, INCOMPLETE, PREVIOUS, CATALOG_V2, CATALOG_V3, CATALOG_V4, CURRENT }

    private fun readHistory(connection: Connection, history: String): State {
        val sql = "SELECT filename, id, author, exectype FROM $history WHERE filename IN (?, ?) OR filename LIKE ?"
        val currentId = if (this == CATALOG) "kordinator-catalog-5" else "kordinator-accounts-1"
        return connection.prepareStatement(sql).use { statement ->
            statement.setString(1, path)
            statement.setString(2, previousFile)
            statement.setString(3, if (this == CATALOG) "liquibase/legacy/%" else "liquibase/standalone/%")
            statement.executeQuery().use { rows ->
                var state = State.EMPTY
                while (rows.next()) {
                    if (state == State.EMPTY) state = State.INCOMPLETE
                    if (rows.getString("author") != "kordinator") continue
                    val file = rows.getString("filename")
                    val id = rows.getString("id")
                    val status = rows.getString("exectype")
                    if (file == path && status in setOf("EXECUTED", "MARK_RAN")) {
                        if (id == currentId) return State.CURRENT
                        if (this == CATALOG) {
                            // История может содержать несколько версий в произвольном порядке.
                            state = maxOf(state, when (id) {
                                "kordinator-catalog-1" -> State.PREVIOUS
                                "kordinator-catalog-2" -> State.CATALOG_V2
                                "kordinator-catalog-3" -> State.CATALOG_V3
                                "kordinator-catalog-4" -> State.CATALOG_V4
                                else -> State.INCOMPLETE
                            })
                        }
                    }
                    if (file == previousFile && id == previousId && status == "EXECUTED") {
                        state = maxOf(state, State.PREVIOUS)
                    }
                }
                state
            }
        }
    }
}
