package su.nnedition.kord.service.media

import su.nnedition.kord.domain.MusicFolder
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.concurrent.CompletableFuture

/** Один проход по каталогу может обслуживать несколько заданий из разных библиотек. */
internal class MediaLibraryScanRun(folders: List<MusicFolder>) {
    val completion = CompletableFuture<Unit>()
    private val progress = folders.associate { requireNotNull(it.id) to FolderProgress(it.path.toAbsolutePath().normalize()) }

    fun includes(folderId: Int): Boolean = folderId in progress

    fun includes(folder: MusicFolder): Boolean =
        progress[folder.id]?.root == folder.path.toAbsolutePath().normalize()

    fun progress(folderId: Int): Pair<Long, Long> =
        progress[folderId]?.snapshot() ?: (0L to 0L)

    fun trackVisited(folderId: Int, relativePath: Path) {
        progress[folderId]?.record(relativePath)
    }

    private class FolderProgress(val root: Path) {
        private var tracks = 0L
        private var errors = 0L

        fun record(relativePath: Path) {
            val file = root.resolve(relativePath).normalize()
            val valid = file.startsWith(root) && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
            synchronized(this) {
                if (valid) tracks++ else errors++
            }
        }

        @Synchronized
        fun snapshot(): Pair<Long, Long> = tracks to errors
    }
}
