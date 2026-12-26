package su.nnedition.kord.dao

import java.nio.file.Path
import javax.sql.DataSource
import su.nnedition.kord.dao.database.DatabaseChangeLogSupport

class DatabaseDao @JvmOverloads constructor(
    jdbcHelper: JdbcHelper,
    accountSource: DataSource? = null,
) : AbstractDao(jdbcHelper) {
    private val source = jdbcHelper.getDataSource()
    private val changeLogs = DatabaseChangeLogSupport(accountSource, accountSource === source)

    fun withAccounts(accounts: DataSource?): DatabaseDao = DatabaseDao(getJdbcHelper(), accounts)

    fun exportDB(folder: Path): Boolean = source.connection.use { changeLogs.export(folder, it) }

    fun importDB(folder: Path) {
        val importer = changeLogs.importer(folder)
        source.connection.use(importer::accept)
    }
}
