package su.nnedition.kord.runtime

import liquibase.Contexts
import liquibase.LabelExpression
import liquibase.Liquibase
import liquibase.Scope
import liquibase.database.DatabaseFactory
import liquibase.database.jvm.JdbcConnection
import liquibase.resource.ClassLoaderResourceAccessor
import su.nnedition.kord.runtime.migrations.ExtractCustomAvatars
import javax.sql.DataSource

/** Выполняет независимые changelog каталога и учётных записей с общим жизненным циклом Liquibase. */
object RuntimeLiquibaseMigrator {
    private const val CHANGELOG_PREFIX = "classpath:"
    private const val DEFAULT_CHANGELOG = "classpath:liquibase/db-changelog.xml"

    fun update(configuration: RuntimeConfiguration, dataSource: DataSource) {
        val enabled = configuration.getBooleanProperty(RuntimeConfiguration.DATABASE_MIGRATION_ENABLED_KEY,
            configuration.getBooleanProperty("spring.liquibase.enabled", true))
        if (!enabled) return

        val changelog = (configuration.getProperty(
            RuntimeConfiguration.DATABASE_MIGRATION_CHANGELOG_KEY,
            configuration.getProperty("spring.liquibase.change-log", DEFAULT_CHANGELOG),
        ) ?: DEFAULT_CHANGELOG).removePrefix(CHANGELOG_PREFIX)
        val contexts = Contexts(configuration.getProperty(
            RuntimeConfiguration.DATABASE_MIGRATION_CONTEXTS_KEY,
            configuration.getProperty("spring.liquibase.contexts", ""),
        ) ?: "")
        val labels = LabelExpression(configuration.getProperty(
            RuntimeConfiguration.DATABASE_MIGRATION_LABEL_FILTER_KEY,
            configuration.getProperty("spring.liquibase.label-filter", ""),
        ) ?: "")

        val parameters = configuration.prefixedOptions(
            RuntimeConfiguration.DATABASE_MIGRATION_PARAMETERS_PREFIX,
            "spring.liquibase.parameters.",
        )
        // Контекст действует только во время миграции каталога. XML и контрольные суммы остаются прежними.
        val avatars = configuration.kordinatorHome.resolve("avatars").toAbsolutePath().normalize()
        Scope.child(ExtractCustomAvatars.DIRECTORY_KEY, avatars) {
            migrate(dataSource, changelog, contexts, labels, parameters)
        }
    }

    internal fun updateAccounts(dataSource: DataSource) {
        migrate(dataSource, "liquibase/standalone/db.changelog-master.xml", Contexts(), LabelExpression(), emptyMap())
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
            Liquibase(changelog, resources, database).use { liquibase ->
                parameters.forEach { (key, value) -> liquibase.changeLogParameters.set(key, value) }
                liquibase.update(contexts, labels)
            }
        }
    }
}
