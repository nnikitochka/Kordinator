package su.nnedition.kord.service

import com.google.common.io.MoreFiles
import org.apache.commons.io.input.BOMInputStream
import org.apache.commons.lang3.StringUtils
import su.nnedition.kord.controller.captions.CaptionInfo
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.io.InputStreamReaderThread
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.metadata.MetaData
import su.nnedition.kord.service.metadata.MetaDataParser
import su.nnedition.kord.service.metadata.MetaDataParserFactory
import org.slf4j.LoggerFactory
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path

open class CaptionService(
    private val mediaFileService: MediaFileService,
    private val mediaFolderService: MediaFolderService,
    private val settingsService: SettingsService,
    private val metaDataParserFactory: MetaDataParserFactory
) {
    @Throws(IOException::class)
    open fun openConverted(inputFile: Path, identifier: String, format: String): InputStream {
        val split = StringUtils.split(settingsService.getSubtitlesExtractionCommand())!!
        val command = split.map { argument ->
            when {
                argument == split[0] -> SettingsEnvironment.resolveTranscodeExecutable(argument, argument)
                argument.contains("%s") -> argument.replace("%s", inputFile.toString())
                argument.contains("%i") -> argument.replace("%i", identifier)
                argument.contains("%f") -> argument.replace("%f", getForceFormat(format))
                else -> argument
            }
        }
        val process = ProcessBuilder(command).start()

        // Необходимо читать stderr процесса, иначе он может заблокироваться.
        InputStreamReaderThread(
            process.errorStream,
            "subs-extraction-error-stream-$inputFile",
            true
        ).start()
        return object : FilterInputStream(process.inputStream) {
            @Throws(IOException::class)
            override fun close() {
                try {
                    super.close()
                } finally {
                    process.destroy()
                }
            }
        }
    }

    open fun listCaptions(video: MediaFile): List<CaptionInfo> {
        val metaData = getVideoMetaData(video)
        val internalCaptions = metaData?.subtitleTracks.orEmpty().map { track ->
            CaptionInfo(
                track.id.toString(),
                CaptionInfo.Location.INTERNAL,
                getDisplayFormat(track.codec!!),
                track.language!!
            )
        }
        val externalCaptions = findExternalCaptionsForVideo(video).map { caption ->
            CaptionInfo(
                caption.toString(), // Пока раскрывает внутреннюю структуру
                CaptionInfo.Location.EXTERNAL,
                MoreFiles.getFileExtension(caption),
                caption.fileName.toString()
            )
        }
        return internalCaptions + externalCaptions
    }

    open fun getVideoMetaData(video: MediaFile): MetaData? {
        val videoFullPath = video.getFullPath(mediaFolderService.getMusicFolderById(video.folderId)!!.path)
        val parser: MetaDataParser? = metaDataParserFactory.getParser(videoFullPath)
        return parser?.getMetaData(videoFullPath)
    }

    @Throws(IOException::class)
    open fun openExternal(captionsFile: Path, format: String): InputStream {
        val input = Files.newInputStream(captionsFile)
        return if (format == "vtt") input else BOMInputStream(input)
    }

    open fun findExternalCaptionsForVideo(video: MediaFile): List<Path> {
        val parent = mediaFileService.getParentOf(video) ?: return emptyList()
        val parentPath = parent.getFullPath(mediaFolderService.getMusicFolderById(parent.folderId)!!.path)
        return try {
            Files.walk(parentPath).use { children ->
                children.filter(Files::isRegularFile)
                    .filter { CAPTION_FORMATS.contains(MoreFiles.getFileExtension(it)) }
                    .toList()
            }
        } catch (e: IOException) {
            LOG.warn("Could not retrieve directory list for {} to find subtitle files for {}", parentPath, video, e)
            emptyList()
        }
    }

    companion object {
        private const val CAPTION_FORMAT_VTT = "vtt"
        private const val CAPTION_FORMAT_SRT = "srt"
        private val CAPTION_FORMATS = setOf(CAPTION_FORMAT_VTT, CAPTION_FORMAT_SRT)
        private val LOG = LoggerFactory.getLogger(CaptionService::class.java)

        @JvmStatic
        fun getForceFormat(format: String): String = if (format == "vtt") "webvtt" else format

        @JvmStatic
        fun getDisplayFormat(format: String): String = when (format) {
            "webvtt" -> "vtt"
            "subrip" -> "srt"
            else -> format
        }
    }
}
