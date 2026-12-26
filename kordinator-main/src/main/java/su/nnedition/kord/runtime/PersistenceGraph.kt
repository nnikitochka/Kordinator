package su.nnedition.kord.runtime

import javax.sql.DataSource
import su.nnedition.kord.dao.JdbcHelper
import su.nnedition.kord.dao.settings.LocalUserSettingsStore
import su.nnedition.kord.health.DatabaseHealthIndicator
import su.nnedition.kord.repository.settings.LocalUserSettingsRepository

/** Компоненты каталога используют общий пул, вспомогательный класс JDBC и менеджер транзакций. */
class PersistenceGraph internal constructor(val dataSource: DataSource) {
    val jdbcHelper = JdbcHelper(dataSource)
    val transactionManager = jdbcHelper.getTransactionManager()
    val daos = DaoGraph(jdbcHelper)
    val healthIndicator = DatabaseHealthIndicator(dataSource)
    internal val userSettings: LocalUserSettingsRepository by lazy { LocalUserSettingsStore(dataSource) }
}
