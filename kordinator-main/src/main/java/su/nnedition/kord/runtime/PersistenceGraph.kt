package su.nnedition.kord.runtime

import javax.sql.DataSource
import su.nnedition.kord.dao.JdbcHelper
import su.nnedition.kord.dao.settings.LocalUserSettingsStore
import su.nnedition.kord.health.DatabaseHealthIndicator

/** Catalog components share the same pool, JDBC helper and transaction manager. */
class PersistenceGraph internal constructor(val dataSource: DataSource) {
    val jdbcHelper = JdbcHelper(dataSource)
    val transactionManager = jdbcHelper.getTransactionManager()
    val daos = DaoGraph(jdbcHelper)
    val healthIndicator = DatabaseHealthIndicator(dataSource)
    internal val userSettings by lazy { LocalUserSettingsStore(dataSource) }
}
