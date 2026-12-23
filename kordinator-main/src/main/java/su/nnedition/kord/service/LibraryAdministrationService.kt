package su.nnedition.kord.service

import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.library.scan.LibraryScan
import su.nnedition.kord.service.library.scan.LibraryScanService
import su.nnedition.kord.service.media.MediaFolderService
import java.nio.file.Path

/** Общие операции изменения библиотек. Формат HTTP-ответов остаётся у вызывающего маршрута. */
class LibraryAdministrationService(
    private val folders: MediaFolderService,
    private val accounts: LocalAuthService?,
    private val scans: LibraryScanService?,
) {
    @Synchronized
    fun create(folder: MusicFolder) = folders.createMusicFolder(folder)

    @Synchronized
    fun renameOrMove(id: Int, name: String, path: Path?): Update = withScanLock {
        val before = currentFolder(id)
        val after = MusicFolder(before.id, path ?: before.path, name, before.type, before.isEnabled(), before.changed)
        // Одиночный PUT по контракту возвращает 202 только вместе с ID задания.
        validatePathChange(before, after, enqueueScan = true)
        applyUpdate(before, after, enqueueScan = true)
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
        if (newFolder != null) create(newFolder)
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

    enum class UpdateFailure { NOT_FOUND, SCAN_REQUIRED, SCAN_IN_PROGRESS, SCAN_UNAVAILABLE }

    class UpdateException(val failure: UpdateFailure, message: String) : IllegalArgumentException(message)
}
