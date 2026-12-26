package su.nnedition.kord.dao

import java.nio.file.Path
import javax.sql.DataSource
import su.nnedition.kord.dao.database.DatabaseChangeLogSupport
import su.nnedition.kord.repository.database.DatabaseRepository

class DatabaseDao @JvmOverloads constructor(
    jdbcHelper: JdbcHelper,
    accountSource: DataSource? = null,
) : AbstractDao(jdbcHelper), DatabaseRepository {
    private val source = jdbcHelper.getDataSource()
    private val changeLogs = DatabaseChangeLogSupport(accountSource, accountSource === source)

    fun withAccounts(accounts: DataSource?): DatabaseDao = DatabaseDao(getJdbcHelper(), accounts)

    override fun exportDB(folder: Path): Boolean = source.connection.use { changeLogs.export(folder, it) }

    override fun importDB(folder: Path) {
        val importer = changeLogs.importer(folder)
        source.connection.use(importer::accept)
    }
}
