package su.nnedition.kord.runtime

import javax.sql.DataSource

internal fun installHistoricalAccounts(source: DataSource) {
    val path = "classpath:liquibase/test/historical-accounts.xml"
    val options = mapOf(RuntimeConfiguration.DATABASE_MIGRATION_CHANGELOG_KEY to path)
    RuntimeLiquibaseMigrator.update(RuntimeConfiguration(options), source)
}
