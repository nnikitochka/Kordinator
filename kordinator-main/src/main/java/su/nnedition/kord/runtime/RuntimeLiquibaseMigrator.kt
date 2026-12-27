package su.nnedition.kord.runtime

import liquibase.Contexts
import liquibase.LabelExpression
import liquibase.Liquibase
import liquibase.Scope
import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.database.jvm.JdbcConnection
import liquibase.resource.ClassLoaderResourceAccessor
import su.nnedition.kord.runtime.migrations.ExtractCustomAvatars
import java.sql.Connection
import javax.sql.DataSource

/** Выполняет независимые changelog каталога и учётных записей с общим жизненным циклом Liquibase. */
object RuntimeLiquibaseMigrator {
    private const val CHANGELOG_PREFIX = "classpath:"
    private const val CATALOG = "liquibase/db-changelog.xml"
    private const val ACCOUNTS = "liquibase/standalone/db.changelog-master.xml"

    fun update(configuration: RuntimeConfiguration, dataSource: DataSource) {
        if (!configuration.getBooleanProperty(RuntimeConfiguration.DATABASE_MIGRATION_ENABLED_KEY, true)) return

        val changelog = (configuration.getProperty(RuntimeConfiguration.DATABASE_MIGRATION_CHANGELOG_KEY)
            ?: CATALOG).removePrefix(CHANGELOG_PREFIX)
        val contexts = Contexts(configuration.getProperty(RuntimeConfiguration.DATABASE_MIGRATION_CONTEXTS_KEY).orEmpty())
        val labels = LabelExpression(configuration.getProperty(RuntimeConfiguration.DATABASE_MIGRATION_LABEL_FILTER_KEY).orEmpty())
        val parameters = configuration.prefixedOptions(RuntimeConfiguration.DATABASE_MIGRATION_PARAMETERS_PREFIX)
        // Контекст действует только во время миграции каталога. XML и контрольные суммы остаются прежними.
        val avatars = configuration.kordinatorHome.resolve("avatars").toAbsolutePath().normalize()
        Scope.child(ExtractCustomAvatars.DIRECTORY_KEY, avatars) {
            migrate(dataSource, changelog, contexts, labels, parameters)
        }
    }

    internal fun updateAccounts(dataSource: DataSource) {
        migrate(dataSource, ACCOUNTS, Contexts(), LabelExpression(), emptyMap())
    }

    // Каталог и учётные записи могут иметь общий журнал или разные базы.
    private fun selectChangelog(connection: Connection, database: Database, changelog: String): String {
        if (database.shortName !in setOf("hsqldb", "postgresql", "mysql", "mariadb")) return changelog
        val component = when (changelog) {
            CATALOG -> "catalog"
            ACCOUNTS -> "accounts"
            else -> return changelog
        }
        val baseline = "liquibase/baseline/$component-baseline.xml"
        fun hasTable(name: String): Boolean {
            val metadata = connection.metaData
            val table = when {
                metadata.storesUpperCaseIdentifiers() -> name.uppercase()
                metadata.storesLowerCaseIdentifiers() -> name.lowercase()
                else -> name
            }
            return metadata.getTables(connection.catalog, connection.schema, table, arrayOf("TABLE")).use { rows ->
                while (rows.next()) if (rows.getString("TABLE_NAME") == table) return true
                false
            }
        }

        val upgrade = "liquibase/baseline/$component-upgrade.xml"
        val history = database.databaseChangeLogTableName
        if (hasTable(history)) {
            connection.prepareStatement("SELECT 1 FROM $history WHERE filename = ? AND id = ?").use { statement ->
                statement.setString(1, baseline)
                statement.setString(2, "kordinator-$component-1")
                statement.executeQuery().use { if (it.next()) return baseline }
            }
        }
        val existing = hasTable(if (changelog == CATALOG) "users" else "local_user")
        return if (existing) upgrade else baseline
    }

    private fun migrate(
        dataSource: DataSource,
        changelog: String,
        contexts: Contexts,
        labels: LabelExpression,
        parameters: Map<String, String>,
    ) {
        System.setProperty("liquibase.analytics.enabled", "false")
        dataSource.connection.use { connection ->
            val database = DatabaseFactory.getInstance()
                .findCorrectDatabaseImplementation(JdbcConnection(connection))
            val resources = ClassLoaderResourceAccessor(RuntimeLiquibaseMigrator::class.java.classLoader)
            val path = selectChangelog(connection, database, changelog)
            Liquibase(path, resources, database).use { liquibase ->
                if (path.startsWith("liquibase/baseline/catalog-") && database.shortName in setOf("mysql", "mariadb")) {
                    val limit = parameters["mysqlVarcharLimit"]?.toInt() ?: 255
                    require(limit > 0) { "mysqlVarcharLimit must be positive" }
                    liquibase.changeLogParameters.set("mysqlVarcharLimit", limit.toString())
                }
                parameters.forEach { (key, value) -> liquibase.changeLogParameters.set(key, value) }
                liquibase.update(contexts, labels)
            }
        }
    }
}
