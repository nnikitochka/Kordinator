package su.nnedition.kord.service

import su.nnedition.kord.model.ReleaseDate

import org.apache.commons.io.FilenameUtils
import org.apache.commons.lang.ObjectUtils
import org.apache.commons.lang.StringUtils
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.security.CallerContext
import su.nnedition.kord.security.AuthorizationPolicy
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.metadata.MetaData
import su.nnedition.kord.service.metadata.MetaDataParser
import su.nnedition.kord.service.metadata.MetaDataParserFactory
import org.slf4j.LoggerFactory

open class TagEditService(
    private var metaDataParserFactory: MetaDataParserFactory,
    private var mediaFileService: MediaFileService,
    private val mediaFolderService: MediaFolderService,
) {
    private val authorizationPolicy = AuthorizationPolicy()

    /** Обновляет теги, возвращая `UPDATED`, `SKIPPED` или сообщение об ошибке для пользователя. */
    open fun setTags(data: TrackTagUpdate, callerContext: CallerContext): String {
        try {
            val file = mediaFileService.getMediaFile(data.mediaFileId)
                ?: throw IllegalArgumentException("Media file not found")
            if (!authorizationPolicy.hasFolderAccess(callerContext, file)) {
                throw SecurityException("Access denied")
            }
            if (!file.isFile) throw IllegalArgumentException("Media file is not a file")

            val folder: MusicFolder = mediaFolderService.getMusicFolderById(file.folderId)!!
            val filePath = file.getFullPath(folder.path)
            val parser: MetaDataParser? = metaDataParserFactory.getParser(filePath)
            if (parser == null || !parser.isEditingSupported()) {
                return "Tag editing of ${FilenameUtils.getExtension(file.path)} files is not supported."
            }

            val date = when {
                data.updateReleaseDate -> data.releaseDate?.let {
                    requireNotNull(ReleaseDate.parse(it)) { "Invalid release date" }
                }
                data.year != null -> requireNotNull(ReleaseDate.fromYear(data.year)) { "Invalid year" }
                else -> file.releaseDate ?: ReleaseDate.fromYear(file.year)
            }
            val track = if (data.fields?.contains("track") != false) data.track else file.trackNumber
            val changesDate = data.updateReleaseDate || data.year != null
            val artist = if (data.fields?.contains("artist") != false) data.artist.trimToNull() else file.artist
            val changesArtist = artist != file.artist
            val album = if (data.fields?.contains("album") != false) data.album.trimToNull() else file.albumName
            val title = if (data.fields?.contains("title") != false) data.title.trimToNull() else file.title
            val genre = if (data.fields?.contains("genre") != false) data.genre.trimToNull() else file.genre
            val changesAlbumArtist = data.fields?.contains("albumArtist") == true
            val albumArtist = data.albumArtist.trimToNull()

            if (!changesDate && !changesArtist &&
                StringUtils.equals(album, file.albumName) &&
                StringUtils.equals(title, file.title) &&
                StringUtils.equals(genre, file.genre) &&
                !changesAlbumArtist &&
                ObjectUtils.equals(track, file.trackNumber)
            ) {
                return "SKIPPED"
            }

            val newMetaData: MetaData = parser.getMetaData(filePath)
            newMetaData.artist = artist
            newMetaData.updateArtist = changesArtist
            newMetaData.albumName = album
            newMetaData.title = title
            newMetaData.year = date?.year
            newMetaData.releaseDate = date
            newMetaData.updateReleaseDate = changesDate
            newMetaData.genre = genre
            newMetaData.trackNumber = track
            newMetaData.updateAlbumArtist = false
            if (changesAlbumArtist) {
                newMetaData.albumArtist = albumArtist
                newMetaData.updateAlbumArtist = true
            }
            parser.setMetaData(file, newMetaData)

            mediaFileService.refreshMediaFile(file, folder)
            mediaFileService.refreshMediaFile(mediaFileService.getParentOf(file)!!, folder)
            return "UPDATED"
        } catch (exception: SecurityException) {
            throw exception
        } catch (exception: Exception) {
            LOG.warn("Failed to update tags for {}", data.mediaFileId, exception)
            return exception.message ?: "Tag editing failed"
        }
    }

    open fun setMediaFileService(mediaFileService: MediaFileService) {
        this.mediaFileService = mediaFileService
    }

    /** Читает фактически сохранённые теги без подстановки имени файла или исполнителя для значений до и после изменения в журнале. */
    open fun readTagSnapshot(mediaFileId: Int): Map<String, Any?>? {
        return try {
        val file = mediaFileService.getMediaFile(mediaFileId) ?: return null
        val folder = mediaFolderService.getMusicFolderById(file.folderId) ?: return null
        val parser = metaDataParserFactory.getParser(file.getFullPath(folder.path)) ?: return null
        val metadata = parser.getRawMetaData(file.getFullPath(folder.path))
        mapOf(
            "year" to metadata.year,
            "releaseDate" to metadata.releaseDate?.toString(),
            "albumArtist" to metadata.albumArtist,
            "artist" to metadata.artist,
            "album" to metadata.albumName,
            "title" to metadata.title,
            "track" to metadata.trackNumber,
            "genre" to metadata.genre,
        )
        } catch (failure: Exception) {
            LOG.debug("Could not read raw tags for audit snapshot of {}", mediaFileId, failure)
            null
        }
    }

    open fun setMetaDataParserFactory(metaDataParserFactory: MetaDataParserFactory) {
        this.metaDataParserFactory = metaDataParserFactory
    }

    companion object {
        private val LOG = LoggerFactory.getLogger(TagEditService::class.java)
    }
}

private fun String?.trimToNull(): String? = this?.trim()?.takeIf(String::isNotEmpty)
