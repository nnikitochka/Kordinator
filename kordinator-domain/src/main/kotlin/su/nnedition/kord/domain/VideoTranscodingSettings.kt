package su.nnedition.kord.domain

/** Параметры транскодирования видео. */
class VideoTranscodingSettings @JvmOverloads constructor(
    val width: Int,
    val height: Int,
    val timeOffset: Int,
    val duration: Double,
    val audioTrackIndex: Int = 1,
    val hlsSegmentIndex: Int = 0,
    val hlsSegmentFilename: String? = null,
    val outputFilename: String? = null
)
