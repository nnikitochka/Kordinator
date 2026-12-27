package su.nnedition.kord.runtime

import liquibase.Contexts
import liquibase.LabelExpression
import liquibase.Liquibase
import liquibase.Scope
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
    private fun hsqlChangelog(connection: Connection, changelog: String): String {
        val component = when (changelog) {
            CATALOG -> "catalog"
            ACCOUNTS -> "accounts"
            else -> return changelog
        }
        val baseline = "liquibase/baseline/$component-baseline.xml"
        fun hasTable(name: String) = connection.metaData
            .getTables(null, connection.schema, name, arrayOf("TABLE")).use { it.next() }

        val upgrade = "liquibase/baseline/$component-upgrade.xml"
        if (hasTable("DATABASECHANGELOG")) {
            connection.prepareStatement("SELECT 1 FROM databasechangelog WHERE filename = ?").use { statement ->
                statement.setString(1, baseline)
                statement.executeQuery().use { if (it.next()) return baseline }
            }
        }
        val existing = hasTable(if (changelog == CATALOG) "USERS" else "LOCAL_USER")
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
            val path = if (database.shortName == "hsqldb") hsqlChangelog(connection, changelog) else changelog
            Liquibase(path, resources, database).use { liquibase ->
                parameters.forEach { (key, value) -> liquibase.changeLogParameters.set(key, value) }
                liquibase.update(contexts, labels)
            }
        }
    }
}
