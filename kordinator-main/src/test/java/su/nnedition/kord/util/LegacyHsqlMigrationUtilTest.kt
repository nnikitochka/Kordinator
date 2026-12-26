package su.nnedition.kord.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import javax.sql.DataSource
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions
import su.nnedition.kord.dao.DatabaseDao
import su.nnedition.kord.dao.JdbcHelper
import su.nnedition.kord.repository.database.DatabaseRepository

class LegacyHsqlMigrationUtilTest {
    @TempDir
    lateinit var temporaryDirectory: Path

    @Test
    fun missingDatabasePropertiesHaveNoVersionAndNeedNoBackup() {
        val database = temporaryDirectory.resolve("database")

        assertEquals(null, LegacyHsqlMigrationUtil.getHsqlDbVersion(database.toString()))
        assertFalse(LegacyHsqlMigrationUtil.isHsqlDbBackupNeeded(database.toString(), "jdbc:hsqldb:file:$database"))
    }

    @Test
    fun readsDatabaseVersionFromProperties() {
        val database = temporaryDirectory.resolve("database")
        Files.writeString(temporaryDirectory.resolve("database.properties"), "version=2.7.2\n")

        assertEquals("2.7.2", LegacyHsqlMigrationUtil.getHsqlDbVersion(database.toString()))
    }

    @Test
    fun currentHsqlVersionDoesNotRequireBackupButLegacyAndUnknownVersionsDo() {
        Class.forName("org.hsqldb.jdbc.JDBCDriver")
        val database = temporaryDirectory.resolve("database")
        val jdbcUrl = "jdbc:hsqldb:file:$database"
        val properties = temporaryDirectory.resolve("database.properties")

        Files.writeString(properties, "version=2.7.2\n")
        assertFalse(LegacyHsqlMigrationUtil.isHsqlDbBackupNeeded(database.toString(), jdbcUrl))

        Files.writeString(properties, "version=1.8.0\n")
        assertTrue(LegacyHsqlMigrationUtil.isHsqlDbBackupNeeded(database.toString(), jdbcUrl))

        Files.writeString(properties, "version=unknown\n")
        assertTrue(LegacyHsqlMigrationUtil.isHsqlDbBackupNeeded(database.toString(), jdbcUrl))
    }

    @Test
    fun upgradeReadsCredentialsOnlyAfterARequiredBackup() {
        val databaseDirectory = Files.createDirectory(temporaryDirectory.resolve("data"))
        val database = databaseDirectory.resolve("database")
        val url = "jdbc:hsqldb:file:$database;shutdown=true"
        val credentials = { error("Credentials must not be read for this database") }

        LegacyHsqlMigrationUtil.upgradeFileHsqlDbIfNeeded(null, null, credentials)
        LegacyHsqlMigrationUtil.upgradeFileHsqlDbIfNeeded(url, null, credentials)
        Files.writeString(databaseDirectory.resolve("database.properties"), "version=2.7.2\n")
        LegacyHsqlMigrationUtil.upgradeFileHsqlDbIfNeeded(url, null, credentials)
        Files.writeString(databaseDirectory.resolve("database.properties"), "version=1.8.0\n")
        LegacyHsqlMigrationUtil.upgradeFileHsqlDbIfNeeded(url, "jdbc/example", credentials)
        LegacyHsqlMigrationUtil.upgradeFileHsqlDbIfNeeded(url, "", credentials)
        val backupRoot = temporaryDirectory.resolve("backups")
        assertFalse(Files.exists(backupRoot))

        val failure = IllegalStateException("Synthetic credential failure")
        val upgradeFailure = assertThrows(RuntimeException::class.java) {
            LegacyHsqlMigrationUtil.upgradeFileHsqlDbIfNeeded(url, null) {
                val backup = Files.list(backupRoot).use { it.findFirst().orElseThrow() }
                assertEquals("version=1.8.0\n", Files.readString(backup.resolve("database.properties")))
                throw failure
            }
        }
        assertEquals("Failed to upgrade HSQLDB database", upgradeFailure.message)
        assertSame(failure, upgradeFailure.cause)
        assertEquals("version=1.8.0\n", Files.readString(databaseDirectory.resolve("database.properties")))
    }

    @Test
    fun repositoryCopiesDatabaseWithoutOpeningJdbcConnection() {
        val databaseDirectory = Files.createDirectory(temporaryDirectory.resolve("data"))
        Files.writeString(databaseDirectory.resolve("database.properties"), "version=2.7.2\n")
        val script = "CREATE SCHEMA PUBLIC\n"
        Files.writeString(databaseDirectory.resolve("database.script"), script)
        val source = mock(DataSource::class.java)
        val repository: DatabaseRepository = DatabaseDao(JdbcHelper(source))

        val backup = repository.backupHsql(databaseDirectory.resolve("database").toString())

        assertEquals(script, Files.readString(backup.resolve("database.script")))
        assertEquals(script, Files.readString(databaseDirectory.resolve("database.script")))
        verifyNoInteractions(source)
    }

    @Test
    fun backupCopiesDatabaseDirectoryToTimestampedSibling() {
        val databaseDirectory = Files.createDirectory(temporaryDirectory.resolve("data"))
        Files.writeString(databaseDirectory.resolve("database.properties"), "version=2.7.2\n")
        Files.writeString(databaseDirectory.resolve("database.script"), "CREATE SCHEMA PUBLIC\n")

        val backup = LegacyHsqlMigrationUtil.performHsqlDbBackup(databaseDirectory.resolve("database").toString())

        assertTrue(Files.isDirectory(backup))
        assertNotNull(backup.fileName.toString().takeIf { it.startsWith("data.backup.") })
        assertTrue(Files.exists(backup.resolve("database.script")))
    }
}
