package su.nnedition.kord.service

import de.umass.lastfm.Album as LastFmAlbum
import de.umass.lastfm.ImageSize
import su.nnedition.kord.service.lastfm.LAST_FM_API_KEY
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** Выполняет поиск у поставщика обложек и возвращает только записи с пригодным URL изображения. */
class ArtworkSearchService(
    private val imageDownloader: (URI) -> ByteArray = ::downloadLastFmArtwork,
    private val searchProvider: (String) -> List<ArtworkSearchResult> = ::searchLastFm,
) {
    fun search(artist: String?, album: String?): List<ArtworkSearchResult> {
        val cleanArtist = artist?.trim()?.takeIf(String::isNotEmpty)
        val cleanAlbum = album?.trim()?.takeIf(String::isNotEmpty)
        require(cleanArtist != null || cleanAlbum != null) { "Artist or album is required" }
        require((cleanArtist?.length ?: 0) <= MAX_QUERY_LENGTH && (cleanAlbum?.length ?: 0) <= MAX_QUERY_LENGTH) {
            "Artist or album is too long"
        }
        val query = listOfNotNull(cleanArtist, cleanAlbum).joinToString(" ")
        return runCatching { searchProvider(query).take(MAX_RESULTS) }.getOrDefault(emptyList())
    }

    fun downloadSelectedArtwork(artist: String?, album: String?, imageUrl: String): ByteArray {
        val uri = runCatching { URI(imageUrl) }.getOrElse { throw IllegalArgumentException("Artwork URL is invalid", it) }
        require(uri.scheme.equals("https", ignoreCase = true) && uri.userInfo == null && uri.port in listOf(-1, 443)) {
            "Artwork URL must use HTTPS"
        }
        require(uri.host?.lowercase() in ALLOWED_ARTWORK_HOSTS) { "Artwork host is not supported" }
        require(search(artist, album).any { it.imageUrl == uri.toASCIIString() }) {
            "Artwork URL is not one of the search results"
        }
        val bytes = imageDownloader(uri)
        require(bytes.isNotEmpty() && bytes.size <= MAX_ARTWORK_BYTES) { "Artwork must be between 1 byte and 20 MiB" }
        return bytes
    }

    private companion object {
        const val MAX_QUERY_LENGTH = 200
        const val MAX_RESULTS = 50
        const val MAX_ARTWORK_BYTES = 20 * 1024 * 1024
        val ALLOWED_ARTWORK_HOSTS = setOf("lastfm.freetls.fastly.net", "lastfm-img2.akamaized.net")

        fun downloadLastFmArtwork(uri: URI): ByteArray {
            val client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build()
            val request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15)).GET().build()
            val response = client.send(request, HttpResponse.BodyHandlers.ofInputStream())
            response.body().use { body ->
                require(response.statusCode() == 200) { "Artwork provider returned HTTP ${response.statusCode()}" }
                val bytes = body.readNBytes(MAX_ARTWORK_BYTES + 1)
                require(bytes.size <= MAX_ARTWORK_BYTES) { "Artwork must not exceed 20 MiB" }
                return bytes
            }
        }

        fun searchLastFm(query: String): List<ArtworkSearchResult> =
            LastFmAlbum.search(query, LAST_FM_API_KEY).mapNotNull { album ->
                val url = ImageSize.values().reversed()
                    .firstNotNullOfOrNull { size -> album.getImageURL(size)?.takeIf(String::isNotBlank) }
                    ?: return@mapNotNull null
                val artistName = album.artist?.takeIf(String::isNotBlank) ?: return@mapNotNull null
                val albumName = album.name?.takeIf(String::isNotBlank) ?: return@mapNotNull null
                ArtworkSearchResult(url, artistName, albumName)
            }
    }
}
