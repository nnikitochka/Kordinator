package su.nnedition.kord.service.media

import su.nnedition.kord.repository.media.MediaFileRepository
import su.nnedition.kord.repository.media.MusicFolderRepository
import su.nnedition.kord.domain.MusicFolder
import org.apache.commons.io.FilenameUtils
import org.apache.commons.lang3.tuple.Triple
import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.ConcurrentHashMap
import javax.cache.CacheManager

/** Координирует доступ к музыкальным папкам, изменения иерархии и связанную с ними инвалидацию кэша. */
class MediaFolderService @JvmOverloads constructor(
    private val musicFolderDao: MusicFolderRepository,
    private val mediaFileDao: MediaFileRepository,
    private val cacheManager: CacheManager? = null,
) {
    private var cachedMusicFolders: List<MusicFolder>? = null
    private val cachedMusicFoldersPerUser = ConcurrentHashMap<String, List<MusicFolder>>()

    /** Значение null для области доступа разрешает доступ ко всем активным библиотекам, пустая область не разрешает доступ ни к одной. */
    fun accessibleFolders(scope: Set<Long>?, libraryId: Long? = null): List<MusicFolder> =
        getAllMusicFolders(false, false).filter { folder ->
            val id = folder.id?.toLong()
            id != null && (scope == null || id in scope) && (libraryId == null || id == libraryId)
        }

    fun getAllMusicFolders(): List<MusicFolder> = getAllMusicFolders(false, false)

    fun getAllMusicFolders(includeDisabled: Boolean, includeNonExisting: Boolean): List<MusicFolder> {
        val folders = cachedMusicFolders ?: musicFolderDao.getAllMusicFolders().also { cachedMusicFolders = it }
        return folders.filter { folder ->
            (includeDisabled || folder.isEnabled()) && (includeNonExisting || Files.exists(folder.path))
        }
    }

    fun getAllMusicFolders(
        includeDisabled: Boolean,
        includeNonExisting: Boolean,
        includeDeleted: Boolean,
    ): List<MusicFolder> = ArrayList<MusicFolder>().apply {
        addAll(getAllMusicFolders(includeDisabled, includeNonExisting))
        if (includeDeleted) addAll(getDeletedMusicFolders())
    }

    fun getMusicFoldersForUser(username: String): List<MusicFolder> =
        cachedMusicFoldersPerUser.computeIfAbsent(username) { user ->
            musicFolderDao.getMusicFoldersForUser(user).toMutableList().apply {
                retainAll(getAllMusicFolders(false, false))
            }
        }

    fun getMusicFoldersForUser(username: String, selectedMusicFolderId: Int?): List<MusicFolder> =
        getMusicFoldersForUser(username).filter { folder ->
            selectedMusicFolderId == null || selectedMusicFolderId < 0 || folder.id == selectedMusicFolderId
        }

    fun setMusicFoldersForUser(username: String, musicFolderIds: Collection<Int>) {
        musicFolderDao.setMusicFoldersForUser(username, musicFolderIds)
        cachedMusicFoldersPerUser.remove(username)
    }

    fun getMusicFolderById(id: Int?): MusicFolder? = getMusicFolderById(id, false, false)

    fun getMusicFolderById(id: Int?, includeDisabled: Boolean, includeNonExisting: Boolean): MusicFolder? =
        getAllMusicFolders(includeDisabled, includeNonExisting).firstOrNull { id == it.id }

    fun getMusicFolderForFile(file: Path): MusicFolder? = getMusicFolderForFile(file, false, true)

    fun getMusicFolderForFile(file: Path, includeDisabled: Boolean, includeNonExisting: Boolean): MusicFolder? =
        getAllMusicFolders(includeDisabled, includeNonExisting).asSequence()
            .filter { isFileInFolder(file, it.path) }
            .maxByOrNull { it.path.nameCount }

    @Throws(IOException::class)
    fun checkUploadAllowed(file: Path, checkFileExists: Boolean) {
        if (getMusicFolderForFile(file) == null) {
            throw AccessDeniedException(file.toString(), null, "Specified location is not in writable music folder")
        }
        if (checkFileExists && Files.exists(file)) {
            throw FileAlreadyExistsException(file.toString(), null, "File already exists")
        }
    }

    fun createMusicFolder(musicFolder: MusicFolder) {
        val overlaps = getMusicFolderPathOverlaps(musicFolder, getAllMusicFolders(true, true, true))
        if (overlaps.left.isNotEmpty()) {
            throw FolderOverlapException(
                "Music folder with path ${musicFolder.path} overlaps with existing music folder path(s) " +
                    "(${logMusicFolderOverlap(overlaps)}) and can therefore not be created.",
            )
        }

        musicFolderDao.createMusicFolder(musicFolder)
        if (overlaps.middle.isNotEmpty()) {
            val ancestor = overlaps.middle[0]
            musicFolderDao.reassignChildren(ancestor, musicFolder)
            clearMediaFileCache()
        }
        overlaps.right.asSequence()
            .filter { it.id!! < 0 }
            .forEach { deletedFolder ->
                musicFolderDao.reassignChildren(deletedFolder, musicFolder)
                musicFolderDao.deleteMusicFolder(deletedFolder.id)
                clearMediaFileCache()
            }
        clearMusicFolderCache()
    }

    fun deleteMusicFolder(id: Int?) {
        if (mediaFileDao.getMediaFileCount(id) == 0) {
            musicFolderDao.deleteMusicFolder(id)
            clearMusicFolderCache()
            return
        }

        val folder = getMusicFolderById(id, true, true)!!
        val overlaps = getMusicFolderPathOverlaps(folder, getAllMusicFolders(true, true, true))
        if (overlaps.middle.isNotEmpty()) {
            musicFolderDao.reassignChildren(folder, overlaps.middle[0])
            musicFolderDao.deleteMusicFolder(id)
        }

        val deletedId = -id!! - 1
        musicFolderDao.updateMusicFolderId(id, deletedId)
        folder.id = deletedId
        folder.setEnabled(false)
        musicFolderDao.updateMusicFolder(folder)
        mediaFileDao.deleteMediaFiles(deletedId)
        clearMusicFolderCache()
        clearMediaFileCache()
    }

    fun expunge() {
        musicFolderDao.expungeMusicFolders()
    }

    fun updateMusicFolder(musicFolder: MusicFolder) {
        val allIncludingDeleted = getAllMusicFolders(true, true, true)
        val otherFolders = allIncludingDeleted.filter { it.id != musicFolder.id }
        val overlaps = getMusicFolderPathOverlaps(musicFolder, otherFolders)
        val existing = getAllMusicFolders(true, true).firstOrNull { it.id == musicFolder.id }
        if (existing != null && existing.path != musicFolder.path &&
            (overlaps.left.isNotEmpty() || overlaps.middle.isNotEmpty() || overlaps.right.isNotEmpty())
        ) {
            throw FolderOverlapException(
                "Music folder with path ${musicFolder.path} overlaps with existing music folder path(s) " +
                    "(${logMusicFolderOverlap(overlaps)}) and can therefore not be updated.",
            )
        }
        musicFolderDao.updateMusicFolder(musicFolder)
        clearMusicFolderCache()
    }

    fun getDeletedMusicFolders(): List<MusicFolder> = musicFolderDao.getDeletedMusicFolders()

    fun clearMusicFolderCache() {
        cachedMusicFolders = null
        cachedMusicFoldersPerUser.clear()
    }

    fun clearMediaFileCache() {
        cacheManager?.getCache<Any, Any>(MEDIA_FILE_PATH_CACHE)?.removeAll()
        cacheManager?.getCache<Any, Any>(MEDIA_FILE_ID_CACHE)?.removeAll()
    }

    companion object {
        private const val MEDIA_FILE_PATH_CACHE = "mediaFilePathCache"
        private const val MEDIA_FILE_ID_CACHE = "mediaFileIdCache"

        @JvmStatic
        fun isFileInFolder(file: Path, folder: Path): Boolean =
            Paths.get(FilenameUtils.separatorsToUnix(file.toString())).normalize()
                .startsWith(Paths.get(FilenameUtils.separatorsToUnix(folder.toString())).normalize())

        @JvmStatic
        fun getMusicFolderPathOverlaps(
            folder: MusicFolder,
            allFolders: List<MusicFolder>,
        ): Triple<List<MusicFolder>, List<MusicFolder>, List<MusicFolder>> {
            val absolutePath = folder.path.normalize().toAbsolutePath()
            val sameFolders = allFolders.filter { candidate ->
                candidate.path.normalize().toAbsolutePath() == absolutePath && candidate.id != folder.id
            }
            val ancestors = allFolders.filter { candidate ->
                val candidatePath = candidate.path.normalize().toAbsolutePath()
                absolutePath.nameCount > candidatePath.nameCount && absolutePath.startsWith(candidatePath)
            }.sortedByDescending { it.path.nameCount }
            val descendants = allFolders.filter { candidate ->
                val candidatePath = candidate.path.normalize().toAbsolutePath()
                candidatePath.nameCount > absolutePath.nameCount && candidatePath.startsWith(absolutePath)
            }.sortedBy { it.path.nameCount }
            return Triple.of(sameFolders, ancestors, descendants)
        }

        @JvmStatic
        fun logMusicFolderOverlap(
            overlaps: Triple<List<MusicFolder>, List<MusicFolder>, List<MusicFolder>>,
        ): String = buildString {
            append("SAME: ")
            append(overlaps.left.joinToString(",", "[", "]") { it.name })
            append(", ANCESTOR: ")
            append(overlaps.middle.joinToString(",", "[", "]") { it.name })
            append(", DESCENDANT: ")
            append(overlaps.right.joinToString(",", "[", "]") { it.name })
        }
    }
}
