package su.nnedition.kord.service.database

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import kotlinx.serialization.encodeToString
import org.slf4j.LoggerFactory
import su.nnedition.kord.audit.EventJournalArchiveEntry
import su.nnedition.kord.serialization.KordinatorJson
import su.nnedition.kord.util.FileUtil

internal object DatabaseBackupFiles {
    private val LOG = LoggerFactory.getLogger(DatabaseBackupFiles::class.java)

    fun copyEventJournalArchives(backup: Path, archives: List<EventJournalArchiveEntry>) {
        val archiveRoot = backup.resolve("event-journal-archives")
        val copiedRoot = archiveRoot.resolve("archives")
        Files.createDirectories(copiedRoot)
        val manifest = archives.mapIndexed { index, entry ->
            val source = Path.of(entry.path).toAbsolutePath().normalize()
            check(Files.isRegularFile(source)) { "Registered event journal archive is missing: $source" }
            val relative = "archives/${(index + 1).toString().padStart(6, '0')}-${source.fileName}"
            Files.copy(source, archiveRoot.resolve(relative), StandardCopyOption.REPLACE_EXISTING)
            BackupArchiveEntry(entry.path, entry.from.toString(), entry.to.toString(), relative)
        }
        Files.writeString(archiveRoot.resolve("manifest.json"), KordinatorJson.storage.encodeToString(BackupArchiveManifest(manifest)))
    }

    fun deleteObsoleteBackups(backupLocation: Path, retentionCount: Int) {
        if (retentionCount == -1) return
        val prefix = backupLocation.fileName.toString().substringBeforeLast('.')
        try {
            Files.list(backupLocation.parent).use { backups ->
                backups.filter { it.fileName.toString().startsWith(prefix) }
                    .sorted(compareByDescending { Files.readAttributes(it, BasicFileAttributes::class.java).creationTime() })
                    .skip(retentionCount.coerceAtLeast(0).toLong())
                    .forEach { FileUtil.delete(it) }
            }
        } catch (failure: Exception) {
            LOG.warn("Could not clean up DB backups", failure)
        }
    }
}
