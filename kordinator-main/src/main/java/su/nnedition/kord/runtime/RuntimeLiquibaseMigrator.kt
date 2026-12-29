package su.nnedition.kord.runtime

import liquibase.Contexts
import liquibase.LabelExpression
import liquibase.Liquibase
import liquibase.database.DatabaseFactory
import liquibase.database.jvm.JdbcConnection
import liquibase.resource.ClassLoaderResourceAccessor
import javax.sql.DataSource

/** Выполняет независимые changelog каталога и учётных записей с общим жизненным циклом Liquibase. */
object RuntimeLiquibaseMigrator {
    private const val CHANGELOG_PREFIX = "classpath:"
    private const val CATALOG = "liquibase/db-changelog.xml"

    fun update(configuration: RuntimeConfiguration, dataSource: DataSource) {
        if (!configuration.getBooleanProperty(RuntimeConfiguration.DATABASE_MIGRATION_ENABLED_KEY, true)) return

        val changelog = (configuration.getProperty(RuntimeConfiguration.DATABASE_MIGRATION_CHANGELOG_KEY)
            ?: CATALOG).removePrefix(CHANGELOG_PREFIX)
        val contexts = Contexts(configuration.getProperty(RuntimeConfiguration.DATABASE_MIGRATION_CONTEXTS_KEY).orEmpty())
        val labels = LabelExpression(configuration.getProperty(RuntimeConfiguration.DATABASE_MIGRATION_LABEL_FILTER_KEY).orEmpty())
        val parameters = configuration.prefixedOptions(RuntimeConfiguration.DATABASE_MIGRATION_PARAMETERS_PREFIX)
        migrate(dataSource, changelog, contexts, labels, parameters)
    }

    internal fun updateAccounts(dataSource: DataSource) {
        migrate(dataSource, DatabaseBaseline.ACCOUNTS.path, Contexts(), LabelExpression(), emptyMap())
    }

    private fun migrate(
        dataSource: DataSource,
        changelog: String,
        contexts: Contexts,
        labels: LabelExpression,
        parameters: Map<String, String>,
    ) {
        System.setProperty("liquibase.analytics.enabled", "false")
        // Мост SLF4J выводит уровень OFF из Liquibase как ERROR.
        System.setProperty("liquibase.analytics.logLevel", "FINE")
        dataSource.connection.use { connection ->
            val database = DatabaseFactory.getInstance()
                .findCorrectDatabaseImplementation(JdbcConnection(connection))
            val resources = ClassLoaderResourceAccessor(RuntimeLiquibaseMigrator::class.java.classLoader)
            val baseline = if (changelog == CATALOG) DatabaseBaseline.CATALOG else DatabaseBaseline.entries.find { it.path == changelog }
            val path = baseline?.changelog(connection, database) ?: changelog
            Liquibase(path, resources, database).use { liquibase ->
                if (baseline == DatabaseBaseline.CATALOG && database.shortName in setOf("mysql", "mariadb")) {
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
