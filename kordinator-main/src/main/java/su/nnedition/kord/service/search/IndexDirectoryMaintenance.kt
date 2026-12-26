package su.nnedition.kord.service.search

import su.nnedition.kord.service.SettingsEnvironment
import su.nnedition.kord.util.FileUtil
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.regex.Pattern
import org.slf4j.LoggerFactory

/** Удаляет каталоги Lucene, оставшиеся от старых версий индекса. */
class IndexDirectoryMaintenance(private val currentDirectory: Path) {
    @Throws(IOException::class)
    fun deleteOldIndexFiles() {
        Files.list(SettingsEnvironment.getKordinatorHome()).use { files ->
            files.filter { LEGACY_INDEX_PATTERN.matcher(it.fileName.toString()).matches() }
                .forEach { path ->
                    LOG.info("Found legacy index file. Try to delete : {}", path)
                    FileUtil.delete(path)
                }
        }
        Files.list(SettingsEnvironment.getKordinatorHome()).use { files ->
            files.filter { NON_CURRENT_INDEX_PATTERN.matcher(it.fileName.toString()).matches() }
                .filter { it != currentDirectory }
                .forEach { path ->
                    LOG.info("Found old index file. Try to delete : {}", path)
                    FileUtil.delete(path)
                }
        }
    }

    companion object {
        private val LOG = LoggerFactory.getLogger(IndexDirectoryMaintenance::class.java)
        private val LEGACY_INDEX_PATTERN = Pattern.compile("^lucene\\d+$")
        private val NON_CURRENT_INDEX_PATTERN = Pattern.compile("^index\\d+$")
    }
}
