package su.nnedition.kord.service.transcoding

import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.Transcoding
import su.nnedition.kord.domain.VideoTranscodingSettings
import su.nnedition.kord.util.StringUtil
import org.slf4j.LoggerFactory
import su.nnedition.kord.service.SettingsService

/** Параметры HLS, снижения битрейта и метаданные ответа. */
internal class TranscodingPolicy(
    private val settingsService: SettingsService,
    private val tools: TranscodingTools,
) {
    fun parameters(
        mediaFile: MediaFile,
        requestedMaxBitRate: Int?,
        preferredTargetFormat: String?,
        videoSettings: VideoTranscodingSettings?,
    ): TranscodingService.Parameters {
        val result = TranscodingService.Parameters(mediaFile, videoSettings)
        var maxBitRate = requestedMaxBitRate
        val hls = videoSettings?.hlsSegmentFilename != null
        val transcoding = if (hls) Transcoding(null, "hls", mediaFile.format, "ts", settingsService.getHlsCommand(), null, null, true) else null
        if (transcoding != null) {
            result.transcoding = transcoding
            if (maxBitRate == null) {
                maxBitRate = if (mediaFile.isVideo) TranscodingService.DEFAULT_VIDEO_BIT_RATE else 192
            }
        } else if (maxBitRate != null) {
            val bitRate = mediaFile.bitRate
            if (isDownsamplingSupported(mediaFile) && bitRate != null && bitRate > maxBitRate) {
                result.isDownsample = true
            }
        }
        result.maxBitRate = maxBitRate
        result.expectedLength = expectedLength(result)
        result.isRangeAllowed = rangeAllowed(result)
        return result
    }

    fun isDownsamplingSupported(mediaFile: MediaFile?): Boolean {
        if (mediaFile != null && !"mp3".equals(mediaFile.format, ignoreCase = true)) return false
        val command = settingsService.getDownsamplingCommand()?.takeIf { it.isNotBlank() } ?: return false
        return tools.find(StringUtil.split(command)[0]) != null
    }

    fun expectedLength(parameters: TranscodingService.Parameters): Long? {
        val file = parameters.mediaFile
        if (!parameters.isDownsample && !parameters.isTranscode) return file.fileSize
        val duration = file.duration
        val maxBitRate = parameters.maxBitRate
        if (duration == null) {
            log.warn("Unknown duration for {}. Unable to estimate transcoded size.", file)
            return null
        }
        if (maxBitRate == null) {
            log.error("Unknown bit rate for {}. Unable to estimate transcoded size.", file)
            return null
        }
        return Math.round((duration + settingsService.getTranscodeEstimateTimePadding() / 1000.0) * maxBitRate * 1000L / 8L) +
            settingsService.getTranscodeEstimateBytePadding()
    }

    fun rangeAllowed(parameters: TranscodingService.Parameters): Boolean {
        val transcoding = parameters.transcoding
        val steps = when {
            transcoding != null -> listOf(transcoding.step3, transcoding.step2, transcoding.step1)
            parameters.isDownsample -> listOf(settingsService.getDownsamplingCommand())
            else -> return true
        }
        if (parameters.expectedLength == null) return false
        return steps.firstOrNull { it != null }?.contains("%b") ?: false
    }

    companion object {
        private val log = LoggerFactory.getLogger(TranscodingPolicy::class.java)
    }
}
