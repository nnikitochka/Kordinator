package su.nnedition.kord.runtime.config

import java.nio.file.Path
import su.nnedition.kord.runtime.RuntimeConfiguration

internal object RuntimeDefaults {
    private val isWindows: Boolean
        get() = System.getProperty("os.name", "unknown").contains("win", ignoreCase = true)

    fun resolveHome(lookup: (String) -> String?): Path {
        val configured = lookup("kordinator.home")?.takeIf(String::isNotBlank)
            ?: lookup("libresonic.home")?.takeIf(String::isNotBlank)
        return when {
            configured != null -> Path.of(configured.trim())
            isWindows -> Path.of("c:/kordinator")
            else -> Path.of("/var/kordinator")
        }
    }

    fun properties(home: Path): Map<String, String> = linkedMapOf(
        RuntimeConfiguration.HEALTH_STATUS_ORDER_KEY to RuntimeConfiguration.DEFAULT_HEALTH_STATUS_ORDER,
        RuntimeConfiguration.DATABASE_USERNAME_KEY to "sa",
        RuntimeConfiguration.DATABASE_PASSWORD_KEY to "",
        RuntimeConfiguration.DATABASE_DRIVER_KEY to "org.hsqldb.jdbc.JDBCDriver",
        RuntimeConfiguration.DATABASE_URL_KEY to defaultDatabaseUrl(home),
        "logging.file.name" to home.resolve("kordinator.log").toString(),
        RuntimeConfiguration.DATABASE_MIGRATION_ENABLED_KEY to "true",
        RuntimeConfiguration.DATABASE_MIGRATION_CHANGELOG_KEY to "classpath:liquibase/db-changelog.xml",
        RuntimeConfiguration.DATABASE_MIGRATION_CONTEXTS_KEY to "",
        RuntimeConfiguration.DATABASE_MIGRATION_LABEL_FILTER_KEY to "",
        RuntimeConfiguration.DATABASE_MIGRATION_ROLLBACK_FILE_KEY to home.resolve("rollback.sql").toString(),
        RuntimeConfiguration.DATABASE_MIGRATION_MYSQL_VARCHAR_LIMIT_KEY to "255",
        RuntimeConfiguration.DATABASE_MIGRATION_DEFAULT_MUSIC_FOLDER_KEY to if (isWindows) "c:\\music" else "/var/music",
    )

    fun legacyDatabaseUrl(home: Path): String =
        "jdbc:hsqldb:file:${home.resolve("db").resolve(RuntimePropertyFiles.fileSystemAppName(home))}" + HSQL_OPTIONS

    private const val HSQL_OPTIONS =
        ";hsqldb.tx=mvcc;sql.enforce_size=false;sql.char_literal=false;sql.nulls_first=false;sql.pad_space=false" +
            ";hsqldb.defrag_limit=50;shutdown=true"

    private fun defaultDatabaseUrl(home: Path): String = buildString {
        append("jdbc:hsqldb:file:")
        append(home.resolve("db/kordinator"))
        append(";hsqldb.default_table_type=cached;hsqldb.cache_rows=100000;hsqldb.cache_size=65536;hsqldb.applog=0")
        append(HSQL_OPTIONS)
    }
}
