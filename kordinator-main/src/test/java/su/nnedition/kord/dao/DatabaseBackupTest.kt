package su.nnedition.kord.dao

import java.nio.file.Files
import java.nio.file.Path
import javax.sql.DataSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions
import su.nnedition.kord.repository.database.DatabaseRepository

class DatabaseBackupTest {
    @Test
    fun copiesDatabaseDirectoryWithoutOpeningJdbcConnection(@TempDir home: Path) {
        val directory = Files.createDirectory(home.resolve("db"))
        val metadata = Files.writeString(directory.resolve("kordinator.properties"), "version=2.5.0\n")
        val script = Files.writeString(directory.resolve("kordinator.script"), "CREATE SCHEMA PUBLIC\n")
        val source = mock(DataSource::class.java)
        val repository: DatabaseRepository = DatabaseDao(JdbcHelper(source))

        val backup = repository.backupHsql(directory.resolve("kordinator").toString())

        assertEquals(home.resolve("backups"), backup.parent)
        assertTrue(backup.fileName.toString().matches(Regex("""db\.backup\.\d{14}""")))
        assertEquals(-1L, Files.mismatch(metadata, backup.resolve(metadata.fileName)))
        assertEquals(-1L, Files.mismatch(script, backup.resolve(script.fileName)))
        verifyNoInteractions(source)
    }
}
