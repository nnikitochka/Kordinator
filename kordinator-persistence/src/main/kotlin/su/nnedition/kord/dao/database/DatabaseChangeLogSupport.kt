package su.nnedition.kord.dao.database

import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.Timestamp
import java.sql.Types
import java.util.function.Consumer
import javax.sql.DataSource
import liquibase.Contexts
import liquibase.Liquibase
import liquibase.change.ColumnConfig
import liquibase.change.core.InsertDataChange
import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.database.jvm.JdbcConnection
import liquibase.diff.output.DiffOutputControl
import liquibase.diff.output.StandardObjectChangeFilter
import liquibase.integration.commandline.CommandLineUtils
import liquibase.resource.DirectoryResourceAccessor
import su.nnedition.kord.domain.database.DatabaseArchiveFormat.ACCOUNTS_FILE
import su.nnedition.kord.domain.database.DatabaseArchiveFormat.CATALOG_FILE

/** Логические архивы данных для устаревшего каталога и текущего Kordinator API. */
internal class DatabaseChangeLogSupport(
    private val accountSource: DataSource?,
    private val sharedPool: Boolean,
) {
    fun export(folder: Path, legacy: Connection): Boolean {
        Files.createDirectories(folder)
        val includeAccounts = sharedPool || accountSource?.connection?.use { accounts ->
            sameDatabase(legacy, accounts)
        } == true
        val catalog = database(legacy)
        val previousAutoCommit = legacy.autoCommit
        val isolation = legacy.transactionIsolation
        try {
            if (legacy.metaData.supportsTransactionIsolationLevel(Connection.TRANSACTION_REPEATABLE_READ)) {
                legacy.transactionIsolation = Connection.TRANSACTION_REPEATABLE_READ
            }
            legacy.autoCommit = false
            CATALOG_GROUPS.forEachIndexed { index, tables ->
                val contents = if (includeAccounts && "media_file" in tables) tables + "track_lyrics" else tables
                val name = if (includeAccounts && index == 0) CATALOG_FILE else "$index.xml"
                exportTables(folder.resolve(name), catalog, contents)
            }
            if (includeAccounts) exportTables(folder.resolve(ACCOUNTS_FILE), catalog, ACCOUNT_TABLES)
        } finally {
            legacy.rollback()
            legacy.transactionIsolation = isolation
            legacy.autoCommit = previousAutoCommit
        }
        return true
    }

    fun importer(folder: Path): Consumer<Connection> = Consumer { legacy ->
        val files = Files.list(folder).use { it.sorted().toList() }
        val fullArchive = files.any { it.fileName.toString() in setOf(ACCOUNTS_FILE, CATALOG_FILE) }
        if (fullArchive) {
            require(files.map { it.fileName.toString() }.toSet() == fullArchiveEntries()) {
                "Kordinator archive is missing one or more data files"
            }
            // Одна транзакция нужна для каталога и пользовательских ссылок на его идентификаторы.
            val source = checkNotNull(accountSource) { "Kordinator account database is not configured" }
            if (!sharedPool) source.connection.use { accounts ->
                require(sameDatabase(legacy, accounts)) {
                    "A full logical restore requires catalog and account data in the same database schema"
                }
            }
        }
        val database = database(legacy)
        DirectoryResourceAccessor(folder).use { resources ->
            val changelogs = files.map { Liquibase(it.fileName.toString(), resources, database) }
            val changeSets = changelogs.flatMap { it.databaseChangeLog.changeSets }
            val changes = changeSets.flatMap { it.changes }
            val inserts = changes.filterIsInstance<InsertDataChange>()
            val active = inserts.filterNot { it.tableName.lowercase() in RETIRED_TABLES }
            val retired = active.size != inserts.size
            val generatedLegacy = files.all { it.fileName.toString() in legacyArchiveEntries() } &&
                changeSets.all { it.author == EXPORT_AUTHOR } && changes.size == inserts.size

            if (fullArchive || generatedLegacy || retired) {
                require(changes.size == inserts.size) { "Expected data-only Kordinator changelogs" }
                require(!retired || active.isNotEmpty()) { "Archive contains only retired tables" }
                val tableOrder = CATALOG_GROUPS.flatten().toMutableList()
                if (fullArchive) {
                    tableOrder += "track_lyrics"
                    tableOrder += ACCOUNT_TABLES
                }
                restoreData(legacy, database, tableOrder, active)
            } else {
                // Старый API принимал и пользовательские changelog, не только выгрузки kordinator-data.
                clearTables(legacy, CATALOG_GROUPS.flatten())
                changelogs.forEach { it.update(Contexts()) }
            }
        }
    }

    private fun restoreData(
        connection: Connection,
        database: Database,
        tables: List<String>,
        changes: List<InsertDataChange>,
    ) {
        // Не используем Liquibase update: он пишет историю миграций и коммитит каждый changeSet.
        val rowsByTable = changes.groupBy { it.tableName.lowercase() }
        require(rowsByTable.keys.all { it in tables }) { "Unexpected table in database archive" }
        val previousAutoCommit = connection.autoCommit
        connection.autoCommit = false
        try {
            clearTables(connection, tables)
            val statements = mutableMapOf<String, PreparedStatement>()
            try {
                for (table in tables) {
                    for (row in rowsByTable[table].orEmpty()) {
                        require(row.catalogName == null && row.schemaName == null) { "Unexpected schema in database archive" }
                        val columns = row.columns
                        require(columns.isNotEmpty() && columns.all { column ->
                            COLUMN_NAME.matches(column.name) && column.valueComputed == null &&
                                column.valueBlobFile == null && column.valueClobFile == null &&
                                column.valueSequenceNext == null && column.valueSequenceCurrent == null
                        }) { "Expected literal database column values" }
                        val names = columns.joinToString(", ") { database.escapeColumnName(null, null, table, it.name.lowercase()) }
                        val values = columns.joinToString(", ") { "?" }
                        val sql = "insert into $table ($names) values ($values)"
                        val statement = statements.getOrPut(sql) { connection.prepareStatement(sql) }
                        columns.forEachIndexed { index, column ->
                            val parameter = index + 1
                            when (val value = column.valueObject) {
                                // Обёртка Liquibase для XML-чисел сама по себе не является JDBC-типом.
                                is ColumnConfig.ValueNumeric -> statement.setBigDecimal(parameter, value.toString().toBigDecimal())
                                is Timestamp -> statement.setTimestamp(parameter, value)
                                is java.sql.Date -> statement.setDate(parameter, value)
                                is java.sql.Time -> statement.setTime(parameter, value)
                                is java.util.Date -> statement.setTimestamp(parameter, Timestamp(value.time))
                                is String -> if (database.shortName == "postgresql") {
                                    // PostgreSQL определяет тип строки по колонке, в том числе для JSON/JSONB.
                                    statement.setObject(parameter, value, Types.OTHER)
                                } else statement.setString(parameter, value)
                                else -> statement.setObject(parameter, value)
                            }
                        }
                        statement.executeUpdate()
                    }
                }
            } finally {
                statements.values.forEach(PreparedStatement::close)
            }
            if (database.shortName == "postgresql") {
                val identifiedTables = rowsByTable.filterValues { rows ->
                    rows.first().columns.any { it.name.equals("id", ignoreCase = true) }
                }.keys
                advancePostgresSequences(connection, identifiedTables)
            }
            connection.commit()
        } catch (failure: Throwable) {
            runCatching { connection.rollback() }.onFailure(failure::addSuppressed)
            throw failure
        } finally {
            connection.autoCommit = previousAutoCommit
        }
    }

    private fun clearTables(connection: Connection, tables: List<String>) {
        connection.createStatement().use { statement ->
            for (table in tables.asReversed()) statement.executeUpdate("delete from $table")
        }
    }

    private fun advancePostgresSequences(connection: Connection, tables: Set<String>) {
        // PostgreSQL в отличие от HSQLDB/MySQL не продвигает sequence при INSERT с явным id.
        connection.prepareStatement("select pg_get_serial_sequence(?, 'id')").use { findSequence ->
            for (table in tables) {
                findSequence.setString(1, table)
                val sequence = findSequence.executeQuery().use { rows -> if (rows.next()) rows.getString(1) else null } ?: continue
                connection.createStatement().use { statement ->
                    val nextId = statement.executeQuery("select max(id) + 1 from $table").use { rows ->
                        if (rows.next()) rows.getLong(1) else 0L
                    }
                    val lastId = statement.executeQuery("select last_value from $sequence").use { rows ->
                        if (rows.next()) rows.getLong(1) else 0L
                    }
                    if (nextId > lastId) statement.execute("alter sequence $sequence restart with $nextId")
                }
            }
        }
    }

    private fun exportTables(file: Path, database: Database, tables: List<String>) {
        if (tables.isEmpty()) {
            Files.writeString(file, EMPTY_CHANGELOG)
            return
        }
        val filter = StandardObjectChangeFilter(
            StandardObjectChangeFilter.FilterType.INCLUDE,
            tables.joinToString(",") { "table:(?i)^$it$" },
        )
        val output = DiffOutputControl(false, false, false, null)
        output.setObjectChangeFilter(filter)
        CommandLineUtils.doGenerateChangeLog(file.toString(), database, null, null, "data", EXPORT_AUTHOR, null, null, output)
        // Liquibase не создаёт файл для пустой группы, но состав архива должен быть полным.
        if (Files.notExists(file)) Files.writeString(file, EMPTY_CHANGELOG)
    }

    private fun database(connection: Connection): Database =
        DatabaseFactory.getInstance().findCorrectDatabaseImplementation(JdbcConnection(connection))

    private fun sameDatabase(legacy: Connection, accounts: Connection): Boolean =
        legacy.metaData.url == accounts.metaData.url && legacy.catalog == accounts.catalog && legacy.schema == accounts.schema

    private fun legacyArchiveEntries(): Set<String> = CATALOG_GROUPS.indices.map { "$it.xml" }.toSet()

    private fun fullArchiveEntries(): Set<String> = legacyArchiveEntries() - "0.xml" + CATALOG_FILE + ACCOUNTS_FILE

    companion object {
        private const val EXPORT_AUTHOR = "kordinator-data"
        private const val EMPTY_CHANGELOG = "<databaseChangeLog xmlns=\"http://www.liquibase.org/xml/ns/dbchangelog\" " +
            "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" " +
            "xsi:schemaLocation=\"http://www.liquibase.org/xml/ns/dbchangelog " +
            "http://www.liquibase.org/xml/ns/dbchangelog/dbchangelog-latest.xsd\"/>"
        private val COLUMN_NAME = Regex("[A-Za-z_][A-Za-z0-9_]*")

        private val RETIRED_TABLES = setOf(
            "playlist", "playlist_file", "playlist_user", "play_queue", "play_queue_file",
            "share", "share_file", "bookmark", "sonoslink", "user_credentials", "user_settings",
            "player", "player_transcoding", "users", "music_folder_user", "custom_avatar",
            "starred_media_file", "starred_album", "starred_artist", "user_rating",
        )

        // Сохраняем десять частей архива и порядок восстановления внешних ключей.
        private val CATALOG_GROUPS = listOf(
            listOf("music_folder"),
            listOf("transcoding"),
            listOf("album", "artist"),
            listOf("media_file"),
            listOf("media_file_artist"),
            listOf("genre"),
            listOf("music_file_info"),
            listOf("cover_art"),
            emptyList(),
            emptyList(),
        )

        // Сессии входа и токены сброса паролей намеренно не входят в переносимые данные.
        private val ACCOUNT_TABLES = listOf(
            "local_user", "initial_setup", "local_user_settings", "local_user_library",
            "local_user_scrobbling_settings", "local_user_transfer_statistics",
            "user_playlist", "user_playlist_track", "user_playlist_access", "legacy_playlist_import",
            "user_play_queue", "user_play_queue_track", "favorite_track", "favorite_album", "favorite_artist",
            "track_bookmark", "video_bookmark", "track_rating", "album_rating", "user_track_note",
            "legacy_favorite_album", "legacy_album_rating", "legacy_favorite_artist",
            "shared_link", "shared_link_track", "listening_session", "listening_interval",
        )
    }
}
