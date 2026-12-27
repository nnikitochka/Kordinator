package su.nnedition.kord.dao

import java.nio.file.Path
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.sql.DataSource
import org.apache.commons.io.FileUtils
import su.nnedition.kord.dao.database.DatabaseChangeLogSupport
import su.nnedition.kord.repository.database.DatabaseRepository

class DatabaseDao @JvmOverloads constructor(
    jdbcHelper: JdbcHelper,
    accountSource: DataSource? = null,
) : AbstractDao(jdbcHelper), DatabaseRepository {
    private val source = jdbcHelper.getDataSource()
    private val changeLogs = DatabaseChangeLogSupport(accountSource, accountSource === source)

    fun withAccounts(accounts: DataSource?): DatabaseDao = DatabaseDao(getJdbcHelper(), accounts)

    override fun backupHsql(dbPath: String): Path {
        val directory = requireNotNull(Path.of(dbPath).parent) { "HSQLDB backup requires a database directory" }
        val timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
        val backup = directory.resolveSibling("backups").resolve("${directory.fileName}.backup.$timestamp")
        FileUtils.copyDirectory(directory.toFile(), backup.toFile())
        return backup
    }

    override fun exportDB(folder: Path): Boolean = source.connection.use { changeLogs.export(folder, it) }

    override fun importDB(folder: Path) {
        val importer = changeLogs.importer(folder)
        source.connection.use(importer::accept)
    }
}
