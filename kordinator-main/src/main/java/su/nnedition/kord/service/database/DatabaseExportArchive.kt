package su.nnedition.kord.service.database

import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import su.nnedition.kord.dao.database.DatabaseChangeLogSupport
import su.nnedition.kord.util.FileUtil

internal object DatabaseExportArchive {
    fun scope(path: Path): String? = ZipFile(path.toFile()).use { archive ->
        if (archive.getEntry(DatabaseChangeLogSupport.ACCOUNTS_FILE) != null) "catalog-and-accounts" else "catalog-only"
    }

    fun cleanup(path: Path) {
        if (Files.isDirectory(path)) {
            FileUtil.delete(path)
        } else {
            FileUtil.delete(path.parent)
        }
    }

    fun zip(folder: Path): Path {
        val zipPath = folder.resolve("${folder.fileName}.zip")
        Files.newOutputStream(zipPath).use { stream ->
            ZipOutputStream(stream).use { output ->
                Files.list(folder).use { files ->
                    files.filter { it != zipPath }.forEach { file ->
                        output.putNextEntry(ZipEntry(file.fileName.toString()))
                        Files.copy(file, output)
                        output.closeEntry()
                    }
                }
            }
        }
        return zipPath
    }
}
