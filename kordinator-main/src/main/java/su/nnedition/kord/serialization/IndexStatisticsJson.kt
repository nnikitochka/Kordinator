package su.nnedition.kord.serialization

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import su.nnedition.kord.domain.MediaLibraryStatistics
import java.time.Instant

/** Метаданные коммита Lucene сохраняют существующие имена ключей и числовые метки времени. */
object IndexStatisticsJson {
    @Serializable
    private data class Snapshot(
        val artistCount: Int = 0,
        val albumCount: Int = 0,
        val songCount: Int = 0,
        val totalLengthInBytes: Long = 0,
        val totalDurationInSeconds: Double = 0.0,
        @Serializable(with = InstantJsonSerializer::class)
        val scanDate: Instant? = Instant.now(),
    )

    fun encode(value: MediaLibraryStatistics?): Map<String, String>? {
        if (value == null) return null
        val snapshot = Snapshot(value.getArtistCount(), value.getAlbumCount(), value.getSongCount(),
            value.getTotalLengthInBytes(), value.getTotalDurationInSeconds(), value.getScanDate())
        return KordinatorJson.storage.encodeToJsonElement(snapshot).jsonObject
            .mapValues { (_, value) -> value.jsonPrimitive.content }
    }

    fun decode(data: Map<String, String>): MediaLibraryStatistics {
        val json = JsonObject(data.mapValues { (_, value) -> if (value == "null") JsonNull else JsonPrimitive(value) })
        val snapshot = KordinatorJson.storage.decodeFromJsonElement<Snapshot>(json)
        return MediaLibraryStatistics().apply {
            setArtistCount(snapshot.artistCount)
            setAlbumCount(snapshot.albumCount)
            setSongCount(snapshot.songCount)
            setTotalLengthInBytes(snapshot.totalLengthInBytes)
            setTotalDurationInSeconds(snapshot.totalDurationInSeconds)
            setScanDate(snapshot.scanDate)
        }
    }
}
