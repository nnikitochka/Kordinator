package su.nnedition.kord.dao

import java.nio.file.Path
import java.sql.Connection
import java.util.function.Consumer
import javax.sql.DataSource

/** Provides a short-lived connection to database export and import operations. */
class DatabaseDao(jdbcHelper: JdbcHelper) : AbstractDao(jdbcHelper) {
    internal fun usesDataSource(source: DataSource): Boolean = getJdbcHelper().getDataSource() === source

    @Throws(Exception::class)
    fun exportDB(
        tempWorkingDir: Path,
        exportFunction: (Path, Connection) -> Boolean
    ): Boolean = getJdbcHelper().getDataSource().connection.use { connection ->
        exportFunction(tempWorkingDir, connection)
    }

    fun importDB(importFunction: Consumer<Connection>) =
        getJdbcHelper().getDataSource().connection.use(importFunction::accept)
}
