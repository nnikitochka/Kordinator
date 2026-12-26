package su.nnedition.kord.service.metadata

import su.nnedition.kord.service.transcoding.TranscodingTools
import su.nnedition.kord.model.ReleaseDate

import kotlinx.serialization.json.*
import su.nnedition.kord.serialization.KordinatorJson
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.service.media.MediaFolderService
import org.apache.commons.lang3.math.NumberUtils
import org.slf4j.LoggerFactory
import java.io.BufferedInputStream
import java.nio.file.Files
import java.nio.file.Path

/** Читает медиапотоки и теги с помощью ffprobe. */
class FFmpegParser(
    private val mediaFolders: MediaFolderService,
    private val tools: TranscodingTools,
) : MetaDataParser() {
    override fun getRawMetaData(file: Path): MetaData {
        val metadata = MetaData()
        try {
            val ffprobe = tools.resolve("ffprobe")
            val command = listOf(ffprobe, "-v", "quiet", "-print_format", "json", "-show_format", "-show_streams", file.toAbsolutePath().toString())
            val process = Runtime.getRuntime().exec(command.toTypedArray())
            val result = process.inputStream.use { input ->
                BufferedInputStream(input).use { KordinatorJson.storage.parseToJsonElement(it.readBytes().toString(Charsets.UTF_8)).jsonObject }
            }
            populateMetadata(result, metadata)
        } catch (failure: Throwable) {
            LOG.warn("Error when parsing metadata in {}", file, failure)
        }
        return metadata
    }

    override fun setMetaData(file: MediaFile, metaData: MetaData) {
        throw RuntimeException("setMetaData() not supported in ${javaClass.simpleName}")
    }

    override fun isEditingSupported(): Boolean = false
    override fun isApplicable(path: Path): Boolean = Files.isRegularFile(path)
    override fun getOrder(): Int = 100
    override fun getMediaFolderService(): MediaFolderService = mediaFolders

    companion object {
        private val LOG = LoggerFactory.getLogger(FFmpegParser::class.java)
    }
}

internal fun populateMetadata(result: JsonObject, metadata: MetaData) {
    metadata.duration = result["format"]?.jsonObject?.get("duration")?.jsonPrimitive?.doubleOrNull ?: 0.0
    metadata.bitRate = (result["format"]?.jsonObject?.get("bit_rate")?.jsonPrimitive?.intOrNull ?: 0) / 1000
    metadata.albumArtist = ffprobeTag(result, "album_artist")
    metadata.artist = ffprobeTag(result, "artist")
    metadata.albumName = ffprobeTag(result, "album")
    metadata.genre = ffprobeTag(result, "genre")
    metadata.title = ffprobeTag(result, "title")
    val track = ffprobeTag(result, "track")
    if (NumberUtils.isCreatable(track)) metadata.trackNumber = NumberUtils.createInteger(track)
    metadata.releaseDate = ReleaseDate.parse(ffprobeTag(result, "date"))
    metadata.year = metadata.releaseDate?.year
    for (element in result["streams"]?.jsonArray.orEmpty()) {
        val stream = element.jsonObject
        val mediaTrack = Track(stream["index"]!!.jsonPrimitive.int, stream["codec_type"]!!.jsonPrimitive.content,
            stream["tags"]?.jsonObject?.get("language")?.jsonPrimitive?.contentOrNull.orEmpty(), stream["codec_name"]!!.jsonPrimitive.content)
        metadata.addTrack(mediaTrack)
        if (mediaTrack.isVideo && stream.containsKey("width") && stream.containsKey("height")) {
            metadata.width = stream["width"]!!.jsonPrimitive.int
            metadata.height = stream["height"]!!.jsonPrimitive.int
        }
    }
}

private fun ffprobeTag(node: JsonObject, key: String): String? {
    fun tag(source: JsonObject): String? = source["tags"]?.jsonObject?.entries
        ?.firstOrNull { it.key.equals(key, ignoreCase = true) && it.value.jsonPrimitive.contentOrNull?.isNotBlank() == true }
        ?.value?.jsonPrimitive?.contentOrNull
    node["format"]?.jsonObject?.let(::tag)?.let { return it }
    return node["streams"]?.jsonArray.orEmpty().firstNotNullOfOrNull { element ->
        val stream = element.jsonObject
        if (stream["codec_name"]?.jsonPrimitive?.contentOrNull.equals("mjpeg", ignoreCase = true)) null else tag(stream)
    }
}
