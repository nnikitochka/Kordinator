package su.nnedition.kord.service.issue

import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import su.nnedition.kord.domain.metadata.MetadataIssueType
import su.nnedition.kord.domain.metadata.MetadataIssuePage
import su.nnedition.kord.domain.metadata.MetadataIssue
import su.nnedition.kord.repository.media.MediaFileRepository
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.model.ReleaseDate
import su.nnedition.kord.service.media.MediaFolderService
import java.nio.file.Files
import java.nio.file.Path

/** Выявляет проблемы с метаданными по исходным тегам, не считая подстановки сканера явно заданными тегами. */
class MetadataIssueService(
    private val mediaFileDao: MediaFileRepository,
    private val mediaFolderService: MediaFolderService,
) {
    fun findIssues(libraryId: Int?, type: MetadataIssueType?, limit: Int, offset: Int): MetadataIssuePage {
        val all = scanAll().filter { libraryId == null || it.libraryId == libraryId }
        val matching = if (type == null) all else all.filter { type in it.issueTypes }
        return MetadataIssuePage(matching.drop(offset).take(limit), limit, offset, matching.size > offset + limit)
    }

    private fun scanAll(): List<MetadataIssue> {
        val folders = mediaFolderService.getAllMusicFolders(false, false).filter { it.id != null }
        val folderById = folders.associateBy { it.id }
        val directories = HashMap<Pair<Int, String>, MediaFile?>()
        val issues = ArrayList<MetadataIssue>()
        var scanned = 0
        while (true) {
            val files = mediaFileDao.getAudioFiles(SCAN_PAGE_SIZE, scanned, folders)
            if (files.isEmpty()) break
            files.forEach { file ->
                val issue = inspect(file, folderById, directories) ?: return@forEach
                issues.add(issue)
            }
            scanned += files.size
            if (files.size < SCAN_PAGE_SIZE) break
        }
        return issues
    }

    private fun inspect(
        file: MediaFile,
        folders: Map<Int?, MusicFolder>,
        directories: MutableMap<Pair<Int, String>, MediaFile?>,
    ): MetadataIssue? {
        val folderId = file.folderId ?: return null
        val parent = file.parentPath ?: return null
        val folder = folders[folderId] ?: return null
        val directory = directories.getOrPut(folderId to parent) { mediaFileDao.getMediaFile(parent, folderId) } ?: return null
        val directoryId = directory.id ?: return null
        val root = runCatching { folder.path.toRealPath() }.getOrNull() ?: return null
        val path = runCatching { file.getFullPath(folder.path).toRealPath() }.getOrNull() ?: return null
        if (!path.startsWith(root)) return null
        val tags = runCatching { AudioFileIO.read(path.toFile()).tag }.getOrNull() ?: return null
        val sourceAlbumArtist = tags.getFirst(FieldKey.ALBUM_ARTIST)?.trim()?.takeIf(String::isNotEmpty)
        val parsedDate = ReleaseDate.parse(tags.getFirst(FieldKey.YEAR)?.trim())
        val issueTypes = buildList {
            if (parsedDate == null || parsedDate.day == null) add(MetadataIssueType.INCOMPLETE_RELEASE_DATE)
            if (sourceAlbumArtist == null) add(MetadataIssueType.MISSING_ALBUM_ARTIST)
            if (!hasAnyCover(path.parent, tags)) add(MetadataIssueType.MISSING_COVER)
        }
        if (issueTypes.isEmpty()) return null
        return MetadataIssue(
            trackId = file.id ?: return null,
            directoryId = directoryId,
            libraryId = folderId,
            relativePath = file.path ?: return null,
            title = file.title,
            artist = file.artist,
            album = file.albumName,
            albumArtist = sourceAlbumArtist,
            releaseDate = parsedDate?.toString(),
            issueTypes = issueTypes,
        )
    }

    private fun hasAnyCover(directory: Path, tag: Tag): Boolean {
        if (tag.artworkList.isNotEmpty()) return true
        return runCatching {
            Files.list(directory).use { paths ->
                paths.anyMatch { path ->
                    Files.isRegularFile(path) && path.fileName.toString().substringAfterLast('.', "")
                        .lowercase() in COVER_EXTENSIONS
                }
            }
        }.getOrDefault(false)
    }

    private companion object {
        const val SCAN_PAGE_SIZE = 400
        val COVER_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp")
    }
}
