package su.nnedition.kord.service.transcoding

import su.nnedition.kord.repository.playback.TranscodingRepository
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.Transcoding
import su.nnedition.kord.domain.VideoTranscodingSettings
import su.nnedition.kord.service.media.MediaFolderService
import org.slf4j.LoggerFactory
import su.nnedition.kord.service.SettingsService
import java.awt.Dimension
import java.io.IOException
import java.io.InputStream
import java.nio.file.Path

/** Координирует профили транскодирования, решения о его применении и входные потоки внешних процессов. */
class TranscodingService(
    private val transcodingDao: TranscodingRepository,
    private val settingsService: SettingsService,
    mediaFolderService: MediaFolderService,
    private val tools: TranscodingTools,
) {
    val transcodeDirectory: Path get() = tools.directory
    private val policy = TranscodingPolicy(settingsService, tools)
    private val streams = TranscodingStreamFactory(settingsService, mediaFolderService, tools)

    val allTranscodings: List<Transcoding> get() = transcodingDao.allTranscodings

    fun createTranscoding(transcoding: Transcoding) = transcodingDao.createTranscoding(transcoding)

    fun deleteTranscoding(id: Int?) {
        transcodingDao.deleteTranscoding(id)
    }

    fun updateTranscoding(transcoding: Transcoding) {
        transcodingDao.updateTranscoding(transcoding)
    }

    fun getParameters(
        mediaFile: MediaFile,
        maxBitRate: Int?,
        preferredTargetFormat: String?,
        videoTranscodingSettings: VideoTranscodingSettings?,
    ): Parameters = policy.parameters(mediaFile, maxBitRate, preferredTargetFormat, videoTranscodingSettings)

    @Throws(IOException::class)
    fun getTranscodedInputStream(parameters: Parameters): InputStream {
        try {
            parameters.transcoding?.let { return streams.create(it, parameters) }
            if (parameters.isDownsample) return streams.createDownsampled(parameters)
        } catch (failure: IOException) {
            log.warn(
                "Transcoder failed for {} in folder {}. Using original file",
                parameters.mediaFile.path,
                parameters.mediaFile.folderId,
                failure,
            )
        } catch (failure: Exception) {
            log.warn(
                "Transcoder failed for {} in folder {}. Using original file",
                parameters.mediaFile.path,
                parameters.mediaFile.folderId,
                failure,
            )
        }
        return streams.openOriginal(parameters.mediaFile)
    }

    /** Открывает явно заданный профиль, не возвращая молча исходный файл в случае ошибки. */
    @Throws(IOException::class)
    fun openTranscodedInputStream(parameters: Parameters): InputStream = when {
        parameters.transcoding != null -> streams.create(parameters.transcoding!!, parameters)
        parameters.isDownsample -> streams.createDownsampled(parameters)
        else -> throw IllegalArgumentException("An explicit transcoding profile or downsampling request is required")
    }

    val audioDownsamplingCommand: String get() = settingsService.getDownsamplingCommand()

    fun isDownsamplingSupported(mediaFile: MediaFile?): Boolean = policy.isDownsamplingSupported(mediaFile)

    companion object {
        const val FORMAT_RAW = "raw"
        const val DEFAULT_VIDEO_BIT_RATE = 1500
        private val log = LoggerFactory.getLogger(TranscodingService::class.java)

        @JvmStatic
        fun generateTranscodingSubstitutionMap(
            title: String,
            artist: String,
            album: String,
            maxVideoBitRate: String?,
            timeOffset: String?,
            duration: String?,
            width: String?,
            height: String?,
            averageVideoRate: String?,
            audioRate: String?,
            audioTrackIndex: String?,
            hlsSegmentIndex: String?,
            hlsSegmentFilename: String?,
            inputFilename: String,
            outputFilename: String?,
        ): Map<String, String?> = TranscodingCommandSupport.substitutionMap(
            title, artist, album, maxVideoBitRate, timeOffset, duration, width, height,
            averageVideoRate, audioRate, audioTrackIndex, hlsSegmentIndex, hlsSegmentFilename,
            inputFilename, outputFilename,
        )

        @JvmStatic
        fun getSuitableVideoSize(existingWidth: Int?, existingHeight: Int?, peakVideoBitRate: Int): Dimension =
            TranscodingCommandSupport.suitableVideoSize(existingWidth, existingHeight, peakVideoBitRate)

        @JvmStatic
        fun getSuitableAudioBitRate(peakVideoBitRate: Int): Int = TranscodingCommandSupport.suitableAudioBitRate(peakVideoBitRate)

        @JvmStatic
        fun getAverageVideoBitRate(peakVideoBitRate: Int): Int = TranscodingCommandSupport.averageVideoBitRate(peakVideoBitRate)
    }

    class Parameters {
        var isDownsample = false
        var expectedLength: Long? = null
        var isRangeAllowed = false
        val mediaFile: MediaFile
        val videoTranscodingSettings: VideoTranscodingSettings?
        var maxBitRate: Int? = null
        var transcoding: Transcoding? = null
        val isTranscode: Boolean get() = transcoding != null
        var audioStartSeconds: Double? = null
            set(value) {
                require(value == null || value.isFinite() && value >= 0) {
                    "Audio start must be finite and non-negative"
                }
                field = value
            }

        constructor(mediaFile: MediaFile, videoTranscodingSettings: VideoTranscodingSettings?) {
            this.mediaFile = mediaFile
            this.videoTranscodingSettings = videoTranscodingSettings
        }

        constructor(mediaFile: MediaFile, videoTranscodingSettings: VideoTranscodingSettings?, maxBitrate: Int?) :
            this(mediaFile, videoTranscodingSettings) {
            this.maxBitRate = maxBitrate
        }

    }
}
