package su.nnedition.kord.service

import kotlinx.serialization.Serializable

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Comparator
import java.util.function.Consumer
import java.util.function.Function
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.zip.ZipFile
import javax.sql.DataSource
import su.nnedition.kord.dao.DatabaseDao
import su.nnedition.kord.util.FileUtil
import su.nnedition.kord.util.LegacyHsqlMigrationUtil
import org.apache.commons.lang3.StringUtils
import org.slf4j.LoggerFactory
import kotlinx.serialization.encodeToString
import su.nnedition.kord.audit.AuditEvent
import su.nnedition.kord.audit.AuditResult
import su.nnedition.kord.audit.EventJournalArchiveService
import su.nnedition.kord.audit.EventJournalArchiveEntry
import su.nnedition.kord.audit.InitiatorType
import su.nnedition.kord.serialization.KordinatorJson

class DatabaseService @JvmOverloads constructor(
    private val settingsService: SettingsService,
    private val databaseDao: DatabaseDao,
    private val taskService: TaskSchedulingService,
    accountSource: DataSource? = null,
) {
    private val changeLogs = DatabaseChangeLogSupport(
        accountSource,
        accountSource != null && databaseDao.usesDataSource(accountSource),
    )
    @Volatile private var eventJournalArchiveService: EventJournalArchiveService? = null

    fun setEventJournalArchiveService(service: EventJournalArchiveService) {
        eventJournalArchiveService = service
    }

    @Serializable
    data class OperationStatus(
        val version: Long,
        val running: Boolean,
        val failed: Boolean,
        val message: String,
    ) {
        // Keep the former Java record accessors alongside Kotlin properties.
        fun version(): Long = version
        fun running(): Boolean = running
        fun failed(): Boolean = failed
        fun message(): String = message
    }

    @Volatile
    var backupStatus = OperationStatus(0, false, false, "")
        private set

    @Volatile
    var exportStatus = OperationStatus(0, false, false, "")
        private set

    @Volatile
    var importStatus = OperationStatus(0, false, false, "")
        private set

    private val backupTask = Runnable {
        LOG.info("Starting scheduled DB backup")
        runCatching { backupInternal(automatic = true) }
            .onSuccess { LOG.info("Completed scheduled DB backup") }
            .onFailure { LOG.warn("Scheduled DB backup failed") }
    }

    fun init() {
        try {
            schedule()
        } catch (failure: Throwable) {
            LOG.error("Failed to initialize DatabaseService", failure)
        }
    }

    @Synchronized
    private fun schedule() {
        val hoursBetween = settingsService.getDbBackupInterval()
        if (hoursBetween == -1) {
            LOG.info("Automatic DB backup disabled")
            unschedule()
            return
        }

        val firstTime = Instant.now().plusMillis(INITIAL_BACKUP_DELAY_MILLIS)
        taskService.scheduleAtFixedRate("db-backup", backupTask, firstTime, Duration.ofHours(hoursBetween.toLong()), true)
        LOG.info("Automatic DB backup scheduled to run every {} hour(s), starting at {}", hoursBetween, firstTime)
    }

    fun unschedule() {
        taskService.unscheduleTask("db-backup")
    }

    @Synchronized
    fun backup() {
        backupInternal(automatic = false)
    }

    @Synchronized
    private fun backupInternal(automatic: Boolean) {
        backupStatus = OperationStatus(backupStatus.version + 1, true, false, STARTED)
        try {
            if (backuppable()) {
                try {
                    val dbPath = StringUtils.substringBetween(settingsService.getDatabaseUrl(), "jdbc:hsqldb:file:", ";")
                    val backupLocation = eventJournalArchiveService?.withArchiveSnapshot { archives ->
                        val destination = LegacyHsqlMigrationUtil.performHsqlDbBackup(dbPath)
                        copyEventJournalArchives(destination, archives)
                        destination
                    } ?: LegacyHsqlMigrationUtil.performHsqlDbBackup(dbPath)
                    LOG.info("Backed up DB to location: {}", backupLocation)
                    backupStatus = OperationStatus(backupStatus.version, true, false, "location: $backupLocation")
                    deleteObsoleteBackups(backupLocation)
                    if (automatic) recordAutomaticBackup(AuditResult.SUCCESS)
                } catch (failure: Exception) {
                    if (automatic) recordAutomaticBackup(AuditResult.FAILURE)
                    throw RuntimeException("Failed to backup HSQLDB database", failure)
                }
            } else {
                LOG.info("DB unable to be backed up via these means")
            }
            backupStatus = OperationStatus(
                backupStatus.version,
                false,
                false,
                if (backupStatus.message == STARTED) "Backup complete" else backupStatus.message,
            )
        } catch (failure: RuntimeException) {
            val detail = failure.cause?.message ?: failure.message ?: "check server logs"
            LOG.error("Database backup failed: {}", detail, failure)
            backupStatus = OperationStatus(backupStatus.version, false, true, "Backup failed: ${detail.take(180)}")
            throw failure
        }
    }

    private fun recordAutomaticBackup(result: AuditResult) {
        runCatching {
            eventJournalArchiveService?.record(AuditEvent(
                category = "system",
                action = "database_backup",
                initiatorType = InitiatorType.AUTOMATIC,
                targetType = "database",
                targetId = "database",
                result = result,
                summary = if (result == AuditResult.SUCCESS) "Scheduled database backup completed" else "Scheduled database backup failed",
            ))
        }.onFailure { LOG.warn("Could not record scheduled database backup event") }
    }

    private fun copyEventJournalArchives(backup: Path, archives: List<EventJournalArchiveEntry>) {
        val archiveRoot = backup.resolve("event-journal-archives")
        val copiedRoot = archiveRoot.resolve("archives")
        Files.createDirectories(copiedRoot)
        val manifest = archives.mapIndexed { index, entry ->
            val source = Path.of(entry.path).toAbsolutePath().normalize()
            check(Files.isRegularFile(source)) { "Registered event journal archive is missing: $source" }
            val relative = "archives/${(index + 1).toString().padStart(6, '0')}-${source.fileName}"
            Files.copy(source, archiveRoot.resolve(relative), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            BackupArchiveEntry(entry.path, entry.from.toString(), entry.to.toString(), relative)
        }
        Files.writeString(archiveRoot.resolve("manifest.json"), KordinatorJson.storage.encodeToString(BackupArchiveManifest(manifest)))
    }

    @Synchronized
    private fun deleteObsoleteBackups(backupLocation: Path) {
        val backupCount = java.util.concurrent.atomic.AtomicInteger(settingsService.getDbBackupRetentionCount())
        if (backupCount.get() == -1) return

        val backupNamePattern = StringUtils.substringBeforeLast(backupLocation.fileName.toString(), ".")
        try {
            Files.list(backupLocation.parent).use { backups ->
                backups
                    .filter { path -> path.fileName.toString().startsWith(backupNamePattern) }
                    .sorted(
                        Comparator.comparing(
                            Function<Path, FileTime> { path ->
                                try {
                                    Files.readAttributes(path, BasicFileAttributes::class.java).creationTime()
                                } catch (failure: Exception) {
                                    throw RuntimeException(failure)
                                }
                            },
                            Comparator.reverseOrder(),
                        ),
                    )
                    .forEach { path ->
                        if (backupCount.getAndDecrement() <= 0) FileUtil.delete(path)
                    }
            }
        } catch (failure: Exception) {
            LOG.warn("Could not clean up DB backups", failure)
        }
    }

    fun backuppable(): Boolean = settingsService.getDatabaseJNDIName() == null &&
        StringUtils.startsWith(settingsService.getDatabaseUrl(), "jdbc:hsqldb:file:")

    @Synchronized
    fun exportDB(): Path? {
        exportStatus = OperationStatus(exportStatus.version + 1, true, false, STARTED)
        var cleanupPath: Path? = null
        var zipPath: Path? = null
        try {
            val folder = getChangeLogFolder()
            cleanupPath = folder
            databaseDao.exportDB(folder, changeLogs::export)
            exportStatus = OperationStatus(exportStatus.version, true, false, "Local DB extraction complete, compressing...")
            zipPath = zip(folder)
            exportStatus = OperationStatus(exportStatus.version, false, false, "Export complete")
        } catch (failure: Exception) {
            LOG.info("DB Export failed!", failure)
            exportStatus = OperationStatus(exportStatus.version, false, true, "Export failed; check logs")
            cleanupPath?.let(::cleanup)
        }
        return zipPath
    }

    internal fun exportScope(path: Path): String? = ZipFile(path.toFile()).use { archive ->
        if (archive.getEntry(DatabaseChangeLogSupport.ACCOUNTS_FILE) != null) "catalog-and-accounts" else "catalog-only"
    }

    fun cleanup(path: Path) {
        if (Files.isDirectory(path)) {
            FileUtil.delete(path)
        } else {
            FileUtil.delete(path.parent)
        }
    }

    @Throws(Exception::class)
    private fun zip(folder: Path): Path {
        val zipPath = folder.resolve("${folder.fileName}.zip")
        Files.newOutputStream(zipPath).use { output ->
            ZipOutputStream(output).use { zipOutput ->
                Files.list(folder).use { files ->
                    files.filter { file -> file != zipPath }.forEach(
                        Consumer<Path> { file ->
                            try {
                                zipOutput.putNextEntry(ZipEntry(file.fileName.toString()))
                                Files.copy(file, zipOutput)
                                zipOutput.closeEntry()
                            } catch (failure: Exception) {
                                throw RuntimeException(failure)
                            }
                        },
                    )
                }
            }
        }
        return zipPath
    }

    @Synchronized
    fun importDB(path: Path) {
        importStatus = OperationStatus(importStatus.version + 1, true, false, STARTED)
        try {
            if (Files.notExists(path) || !Files.isDirectory(path) || requireNotNull(path.toFile().list()).isEmpty()) {
                importStatus = OperationStatus(importStatus.version, true, false, "Nothing imported")
            } else {
                backup()
                importStatus = OperationStatus(importStatus.version, true, false, "Importing XML")
                databaseDao.importDB(changeLogs.importer(path))
                importStatus = OperationStatus(importStatus.version, true, false, "Import complete. Cleaning up...")
                cleanup(path)
            }
            importStatus = OperationStatus(
                importStatus.version,
                false,
                false,
                if (importStatus.message == "Import complete. Cleaning up...") "Import complete" else importStatus.message,
            )
        } catch (failure: Exception) {
            importStatus = OperationStatus(importStatus.version, false, true, "Import failed; check logs")
            throw failure
        }
    }

    companion object {
        private val LOG = LoggerFactory.getLogger(DatabaseService::class.java)
        private val DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
        private const val INITIAL_BACKUP_DELAY_MILLIS = 5L * 60L * 1000L
        private const val STARTED = "started"

        @JvmStatic
        fun getImportDBFolder(): Path {
            val timestamp = LocalDateTime.now().format(DATE_TIME_FORMATTER)
            return SettingsService.getKordinatorHome().resolve("backups").resolve("kordinator.importDB.$timestamp")
        }

        private fun getChangeLogFolder(): Path {
            val timestamp = LocalDateTime.now().format(DATE_TIME_FORMATTER)
            val parent = Files.createDirectories(SettingsService.getKordinatorHome().resolve("backups"))
            // Экспорт содержит хэши паролей. Закрытая временная папка создаётся атомарно.
            return Files.createTempDirectory(parent, "kordinator.exportDB.$timestamp.")
        }
    }
}
