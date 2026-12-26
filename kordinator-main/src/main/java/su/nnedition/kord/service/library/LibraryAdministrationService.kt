package su.nnedition.kord.service.library

import su.nnedition.kord.service.media.FolderOverlapException
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.domain.library.LibraryScan
import su.nnedition.kord.service.library.scan.LibraryScanService
import su.nnedition.kord.service.media.MediaFolderService
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

/** Общие операции изменения библиотек. Формат HTTP-ответов остаётся у вызывающего маршрута. */
class LibraryAdministrationService(
    private val folders: MediaFolderService,
    private val accounts: LocalAuthService?,
    private val scans: LibraryScanService?,
) {
    @Synchronized
    fun create(name: String, path: String): MusicFolder {
        val normalized = name.trim()
        if (normalized.length !in 1..120 || path.isBlank()) {
            throw UpdateException(UpdateFailure.INVALID, "Library name and path are required")
        }
        val root = readableDirectory(path, creating = true)
        ensureUniqueName(normalized, folders.getAllMusicFolders(true, true, true))
        val folder = MusicFolder(null, root, normalized, MusicFolder.Type.MEDIA, true, Instant.now())
        try {
            folders.createMusicFolder(folder)
        } catch (_: FolderOverlapException) {
            throw UpdateException(UpdateFailure.EXISTS, "Library path overlaps an existing music folder")
        } catch (_: IllegalArgumentException) {
            throw UpdateException(UpdateFailure.INVALID, "Library path is invalid")
        }
        return folder
    }

    @Synchronized
    fun renameOrMove(id: Int, name: String, path: String?): Update {
        val normalized = name.trim()
        if (normalized.length !in 1..120) {
            throw UpdateException(UpdateFailure.INVALID, "Library name must contain 1 to 120 characters")
        }
        val all = folders.getAllMusicFolders(true, true, true)
        if (all.none { it.id == id }) throw UpdateException(UpdateFailure.NOT_FOUND, "Library does not exist")
        ensureUniqueName(normalized, all, id)
        val root = path?.let { readableDirectory(it, creating = false) }
        return withScanLock {
            val before = currentFolder(id)
            val after = MusicFolder(before.id, root ?: before.path, normalized, before.type, before.isEnabled(), before.changed)
            validatePathChange(before, after, enqueueScan = true)
            try {
                applyUpdate(before, after, enqueueScan = true)
            } catch (failure: FolderOverlapException) {
                throw UpdateException(UpdateFailure.EXISTS, requireNotNull(failure.message))
            }
        }
    }

    private fun ensureUniqueName(name: String, all: List<MusicFolder>, exceptId: Int? = null) {
        if (all.any { (exceptId == null || it.id != exceptId) && it.name.equals(name, ignoreCase = true) }) {
            throw UpdateException(UpdateFailure.EXISTS, "A library with that name already exists")
        }
    }

    private fun readableDirectory(value: String, creating: Boolean): Path {
        if (value.isBlank()) throw UpdateException(UpdateFailure.INVALID, "Library path must not be blank")
        val invalidPath = "Library path is not an accessible directory"
        val path = try {
            Path.of(value).toRealPath()
        } catch (_: Exception) {
            throw UpdateException(UpdateFailure.INVALID, if (creating) "Library path is not accessible" else invalidPath)
        }
        if (!Files.isDirectory(path) || !Files.isReadable(path)) {
            throw UpdateException(UpdateFailure.INVALID, if (creating) "Library path must be a readable directory" else invalidPath)
        }
        return path
    }

    /** Проверяем весь пакет на конфликт со сканом до первой мутации. */
    @Synchronized
    fun applySnapshot(
        updates: List<MusicFolder>,
        deletedIds: List<Int>,
        newFolder: MusicFolder?,
        onQueued: (LibraryScan) -> Unit,
    ) = withScanLock {
        val changes = updates.map { after -> currentFolder(requireNotNull(after.id)) to after }
        changes.forEach { (before, after) -> validatePathChange(before, after, enqueueScan = after.isEnabled()) }
        deletedIds.forEach(::delete)
        changes.forEach { (before, after) ->
            applyUpdate(before, after, enqueueScan = after.isEnabled()).scan?.let(onQueued)
        }
        if (newFolder != null) folders.createMusicFolder(newFolder)
    }

    private fun currentFolder(id: Int) = folders.getMusicFolderById(id, true, true)
        ?: throw UpdateException(UpdateFailure.NOT_FOUND, "Library does not exist")

    private fun validatePathChange(before: MusicFolder, after: MusicFolder, enqueueScan: Boolean) {
        if (before.path == after.path) return
        if (scans == null && enqueueScan) {
            throw UpdateException(UpdateFailure.SCAN_REQUIRED, "Library scanning is required to change a library path")
        }
        if (scans?.hasActiveScan(requireNotNull(after.id)) == true) {
            throw UpdateException(UpdateFailure.SCAN_IN_PROGRESS, "Cannot change the library path while a scan is running")
        }
    }

    private fun applyUpdate(before: MusicFolder, after: MusicFolder, enqueueScan: Boolean): Update {
        val pathChanged = before.path != after.path
        val nameChanged = before.name != after.name
        if (!pathChanged) {
            folders.updateMusicFolder(after)
            return Update(after, false, nameChanged, null)
        }

        updatePath(after)
        val scan = if (!enqueueScan) null else try {
            requireNotNull(scans).enqueue(requireNotNull(after.id).toLong())
        } catch (failure: Exception) {
            try {
                updatePath(before)
            } catch (rollbackFailure: Exception) {
                failure.addSuppressed(rollbackFailure)
                throw failure
            }
            if (failure !is IllegalArgumentException) throw failure
            throw UpdateException(UpdateFailure.SCAN_UNAVAILABLE, failure.message ?: "Unable to start library scan")
        }
        return Update(after, true, nameChanged, scan)
    }

    private fun <T> withScanLock(action: () -> T): T =
        if (scans == null) action() else scans.withMutationLock(action)

    private fun updatePath(folder: MusicFolder) {
        folders.updateMusicFolder(folder)
        folders.clearMediaFileCache()
    }

    @Synchronized
    fun delete(id: Int): Boolean {
        if (folders.getMusicFolderById(id, true, true) == null) return false
        folders.deleteMusicFolder(id)
        accounts?.removeLibraryAccess(id.toLong())
        return true
    }

    data class Update(val folder: MusicFolder, val pathChanged: Boolean, val nameChanged: Boolean, val scan: LibraryScan?)

    enum class UpdateFailure { INVALID, EXISTS, NOT_FOUND, SCAN_REQUIRED, SCAN_IN_PROGRESS, SCAN_UNAVAILABLE }

    class UpdateException(val failure: UpdateFailure, message: String) : IllegalArgumentException(message)
}
