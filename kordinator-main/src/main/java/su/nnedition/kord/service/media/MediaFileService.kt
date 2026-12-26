package su.nnedition.kord.service.media

import su.nnedition.kord.repository.media.AlbumRepository
import su.nnedition.kord.repository.media.MediaFileRepository
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.domain.RandomSearchCriteria
import su.nnedition.kord.service.CoverArtService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.metadata.JaudiotaggerParser
import su.nnedition.kord.service.metadata.MetaDataParserFactory
import java.nio.file.Path
import java.nio.file.Paths
import java.time.Instant
import javax.cache.Cache
import javax.cache.CacheManager

/** Фасад для поиска медиафайлов, работы с иерархией, метаданными и каталогом. */
class MediaFileService @JvmOverloads constructor(
    internal var settingsService: SettingsService,
    internal var mediaFileDao: MediaFileRepository,
    internal val mediaFolderService: MediaFolderService,
    internal var albumDao: AlbumRepository,
    internal var parser: JaudiotaggerParser,
    internal var metaDataParserFactory: MetaDataParserFactory,
    internal val coverArtService: CoverArtService,
    cacheManager: CacheManager? = null,
) {
    internal val mediaFilePathCache: Cache<String, MediaFile>? = cacheManager?.getCache(
        "mediaFilePathCache",
        String::class.java,
        MediaFile::class.java
    )
    internal val mediaFileIdCache: Cache<Int, MediaFile>? = cacheManager?.getCache(
        "mediaFileIdCache",
        Int::class.javaObjectType,
        MediaFile::class.java
    )

    internal var memoryCacheEnabled = true
        private set

    internal val lookup by lazy { MediaFileLookup(this) }
    internal val children by lazy { MediaFileChildren(this) }
    internal val metadata by lazy { MediaFileMetadataFactory(this) }
    internal val catalog by lazy { MediaFileCatalog(this) }

    fun getMediaFile(pathName: String): MediaFile? = getMediaFile(Paths.get(pathName))

    fun getMediaFile(fullPath: Path): MediaFile? = lookup.getMediaFile(fullPath, settingsService.isFastCacheEnabled())

    fun getMediaFile(fullPath: Path, minimizeDiskAccess: Boolean): MediaFile? = lookup.getMediaFile(fullPath, minimizeDiskAccess)

    fun getMediaFile(relativePath: String, folderId: Int?): MediaFile? =
        getMediaFile(relativePath, mediaFolderService.getMusicFolderById(folderId)!!)

    fun getMediaFile(relativePath: String, folder: MusicFolder): MediaFile? = getMediaFile(Paths.get(relativePath), folder)

    fun getMediaFile(relativePath: Path, folder: MusicFolder): MediaFile? =
        getMediaFile(relativePath, folder, settingsService.isFastCacheEnabled())

    fun getMediaFile(relativePath: String, folderId: Int?, minimizeDiskAccess: Boolean): MediaFile? =
        getMediaFile(Paths.get(relativePath), mediaFolderService.getMusicFolderById(folderId)!!, minimizeDiskAccess)

    fun getMediaFile(relativePath: Path, folder: MusicFolder, minimizeDiskAccess: Boolean): MediaFile? =
        lookup.getMediaFile(relativePath, folder, minimizeDiskAccess)

    fun getMediaFile(id: Int): MediaFile? = lookup.getMediaFile(id)

    fun getMediaFilesByRelativePath(relativePath: Path): List<MediaFile> =
        mediaFileDao.getMediaFilesByRelativePath(relativePath.toString())

    fun getParentOf(mediaFile: MediaFile): MediaFile? = children.getParentOf(mediaFile, settingsService.isFastCacheEnabled())

    fun getParentOf(mediaFile: MediaFile, minimizeDiskAccess: Boolean): MediaFile? =
        children.getParentOf(mediaFile, minimizeDiskAccess)

    fun getChildrenOf(parent: MediaFile, includeFiles: Boolean, includeDirectories: Boolean, sort: Boolean): List<MediaFile> =
        children.getChildrenOf(parent, includeFiles, includeDirectories, sort, settingsService.isFastCacheEnabled())

    fun getChildrenOf(
        parent: MediaFile,
        includeFiles: Boolean,
        includeDirectories: Boolean,
        sort: Boolean,
        minimizeDiskAccess: Boolean,
    ): List<MediaFile> = children.getChildrenOf(parent, includeFiles, includeDirectories, sort, minimizeDiskAccess)

    fun isRoot(mediaFile: MediaFile): Boolean = children.isRoot(mediaFile)

    fun getRandomSongsForParent(parent: MediaFile, count: Int): List<MediaFile> = catalog.getRandomSongsForParent(parent, count)

    fun getRandomSongs(criteria: RandomSearchCriteria, username: String): List<MediaFile> =
        catalog.getRandomSongs(criteria, username)

    fun removeVideoFiles(files: List<MediaFile>) = catalog.removeVideoFiles(files)

    fun getMediaFileStarredDate(id: Int, username: String): Instant? = catalog.getMediaFileStarredDate(id, username)

    fun populateStarredDate(mediaFiles: List<MediaFile>, username: String) = catalog.populateStarredDate(mediaFiles, username)

    fun populateStarredDate(mediaFile: MediaFile, username: String) = catalog.populateStarredDate(mediaFile, username)

    fun includeMediaFile(candidate: MediaFile, folder: MusicFolder): Boolean = metadata.includeMediaFile(candidate, folder)

    fun includeMediaFile(candidate: Path): Boolean = metadata.includeMediaFile(candidate)

    fun refreshMediaFile(mediaFile: MediaFile, folder: MusicFolder) = metadata.refreshMediaFile(mediaFile, folder)

    fun setMemoryCacheEnabled(enabled: Boolean) {
        memoryCacheEnabled = enabled
        clearMemoryCache()
    }

    fun clearMemoryCache() {
        mediaFilePathCache?.removeAll()
        mediaFileIdCache?.removeAll()
    }

    fun getMemoryCacheEnabled(): Boolean = memoryCacheEnabled

    fun setSettingsService(settingsService: SettingsService) {
        this.settingsService = settingsService
    }

    fun setMediaFileDao(mediaFileDao: MediaFileRepository) {
        this.mediaFileDao = mediaFileDao
    }

    fun getDescendantsOf(ancestor: MediaFile, sort: Boolean): List<MediaFile> = children.getDescendantsOf(ancestor, sort)

    fun setMetaDataParserFactory(metaDataParserFactory: MetaDataParserFactory) {
        this.metaDataParserFactory = metaDataParserFactory
    }

    fun updateMediaFile(mediaFile: MediaFile) = lookup.updateMediaFile(mediaFile)

    fun incrementPlayCount(file: MediaFile) = catalog.incrementPlayCount(file)

    fun setAlbumDao(albumDao: AlbumRepository) {
        this.albumDao = albumDao
    }

    fun setParser(parser: JaudiotaggerParser) {
        this.parser = parser
    }
}
