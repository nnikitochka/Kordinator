package su.nnedition.kord.runtime.migrations

import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.sql.ResultSet
import liquibase.Scope
import liquibase.change.custom.CustomSqlChange
import liquibase.database.Database
import liquibase.database.jvm.JdbcConnection
import liquibase.exception.CustomChangeException
import liquibase.exception.SetupException
import liquibase.exception.ValidationErrors
import liquibase.resource.ResourceAccessor
import liquibase.statement.SqlStatement

class ExtractCustomAvatars : CustomSqlChange {
    override fun getConfirmationMessage() = "Extracted avatars from DB"

    @Throws(SetupException::class)
    override fun setUp() = Unit

    override fun setFileOpener(resourceAccessor: ResourceAccessor) = Unit

    override fun validate(database: Database) = ValidationErrors()

    @Throws(CustomChangeException::class)
    override fun generateStatements(database: Database): Array<SqlStatement> {
        val connection = database.connection as? JdbcConnection ?: return emptyArray()
        val root = Scope.getCurrentScope().get(DIRECTORY_KEY, Path::class.java)
            ?: throw CustomChangeException("Missing avatar directory for catalog migration")
        try {
            connection.prepareStatement("SELECT username, name, mime_type, data FROM custom_avatar").use { statement ->
                statement.executeQuery().use { rows ->
                    while (rows.next()) extract(root, rows)
                }
            }
        } catch (failure: Exception) {
            // Следующий changeSet удаляет столбец data. При ошибке исходные байты должны остаться в БД.
            throw CustomChangeException("Cannot extract avatars into $root", failure)
        }
        return emptyArray()
    }

    private fun extract(root: Path, row: ResultSet) {
        val folder = root.resolve(row.getString("username")).normalize()
        val extension = row.getString("mime_type").substringAfter('/', "").substringBefore(';')
        val file = folder.resolve("${row.getString("name")}.$extension").normalize()
        require(folder.parent == root && file.parent == folder && !Files.isSymbolicLink(folder)) {
            "Invalid avatar path"
        }
        val bytes = row.getBytes("data")
        Files.createDirectories(folder)
        if (Files.exists(file, NOFOLLOW_LINKS)) {
            // После частичной миграции повторно используем только уже извлечённую копию.
            check(Files.isRegularFile(file, NOFOLLOW_LINKS) && Files.size(file) == bytes.size.toLong() &&
                Files.readAllBytes(file).contentEquals(bytes)) { "Conflicting avatar file: $file" }
            return
        }
        val temporary = Files.createTempFile(folder, ".avatar-", ".tmp")
        try {
            Files.write(temporary, bytes)
            Files.move(temporary, file)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    companion object {
        internal const val DIRECTORY_KEY = "su.nnedition.kord.migrations.avatarDirectory"
    }
}
