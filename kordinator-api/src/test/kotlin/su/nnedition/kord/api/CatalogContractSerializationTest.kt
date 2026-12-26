package su.nnedition.kord.api

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import su.nnedition.kord.api.module.album.AlbumDetailsResponse
import su.nnedition.kord.api.module.album.AlbumPage
import su.nnedition.kord.api.module.album.AlbumSummaryResponse
import su.nnedition.kord.api.module.artist.ArtistDetailsResponse
import su.nnedition.kord.api.module.artist.ArtistPage
import su.nnedition.kord.api.module.artist.ArtistSummaryResponse
import su.nnedition.kord.api.module.artist.PopularTrackResponse
import su.nnedition.kord.api.module.artist.PopularTracksResponse
import su.nnedition.kord.api.module.bookmark.BookmarkPage
import su.nnedition.kord.api.module.bookmark.BookmarkResponse
import su.nnedition.kord.api.module.bookmark.SetBookmarkRequest
import su.nnedition.kord.api.module.catalog.AvailableLibraryResponse
import su.nnedition.kord.api.module.catalog.GenreListResponse
import su.nnedition.kord.api.module.catalog.GenreResponse
import su.nnedition.kord.api.module.catalog.VideoPage
import su.nnedition.kord.api.module.catalog.VideoResponse
import su.nnedition.kord.api.module.favorite.album.FavoriteAlbumPage
import su.nnedition.kord.api.module.favorite.artist.FavoriteArtistPage
import su.nnedition.kord.api.module.favorite.track.FavoriteTrackPage
import su.nnedition.kord.api.module.library.KordinatorDirectoryContents
import su.nnedition.kord.api.module.library.KordinatorLibraryEntry
import su.nnedition.kord.api.module.library.KordinatorLibraryFolder
import su.nnedition.kord.api.module.playlist.PlaylistReadersResponse
import su.nnedition.kord.api.module.playlist.PlaylistResponse
import su.nnedition.kord.api.module.playlist.PlaylistSummaryResponse
import su.nnedition.kord.api.module.track.TrackSummaryResponse
import su.nnedition.kord.api.module.playlist.SavePlaylistRequest
import su.nnedition.kord.api.module.playlist.SetPlaylistReadersRequest
import su.nnedition.kord.api.module.rating.AlbumRatingResponse
import su.nnedition.kord.api.module.rating.SetTrackRatingRequest
import su.nnedition.kord.api.module.rating.TrackRatingResponse
import su.nnedition.kord.api.module.search.RandomTrackResponse
import su.nnedition.kord.api.module.search.SearchResponse
import su.nnedition.kord.api.module.search.SimilarTrackPage
import su.nnedition.kord.api.module.search.TopTrackPage
import su.nnedition.kord.api.module.track.TrackPage
import su.nnedition.kord.api.module.track.TrackResponse
import su.nnedition.kord.api.module.track.lyric.TrackLyricLineResponse
import su.nnedition.kord.api.module.track.lyric.TrackLyricsResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CatalogContractSerializationTest {
    private val json = Json { encodeDefaults = true }

    private val trackJson = """{
        "id":4000000001,"libraryId":1,"relativePath":"Artist/track.flac","title":"Трек",
        "artist":"Artist","album":"Album","albumArtist":null,"durationSeconds":180,
        "sizeBytes":5000000000,"modifiedAt":null,"discNumber":null,"trackNumber":null,
        "year":1999,"genre":null,"releaseDate":"1999-03","accentColor":null,
        "artists":["Artist","Guest"],"albumId":"17","artistIds":["4","8"],"albumArtistId":"4"
    }"""

    private val albumJson = """{
        "id":"17","libraryId":1,"name":"Album","artist":"Artist","year":1999,
        "genre":null,"trackCount":1,"durationSeconds":180,"releaseDate":"1999-03","artistId":"4"
    }"""

    private val artistJson = """{"id":"4","libraryId":1,"name":"Artist","albumCount":1,"trackCount":1}"""
    private val videoJson = """{"id":7,"title":"Video","artist":null,"album":null,
        "durationSeconds":null,"sizeBytes":5000000000,"width":1920,"height":1080,"format":"mp4"}"""
    private val genreJson = """{"name":"Rock","trackCount":3,"albumCount":2}"""
    private val entryJson = """{"id":9,"type":"directory","name":"Folder","artist":null,"album":null,"durationSeconds":null,"format":null}"""
    private val bookmarkJson = """{"track":$trackJson,"positionMillis":5000000000,"comment":null,
        "createdAt":"2026-01-01T00:00:00Z","updatedAt":"2026-01-02T00:00:00Z"}"""
    private val playlistTrackJson = """{"id":4000000001,"title":"Трек","artist":"Artist","album":"Album","durationSeconds":180,
        "artists":["Artist","Guest"],"artistIds":["0","4"],"albumId":"12","albumArtistId":"3"}"""

    private inline fun <reified T> golden(raw: String): T {
        val decoded = json.decodeFromString<T>(raw)
        // Сравниваем всю JSON-структуру, включая null, числовые типы, имена полей и порядок списков.
        assertEquals(json.parseToJsonElement(raw), json.parseToJsonElement(json.encodeToString(decoded)))
        return decoded
    }

    @Test
    fun catalogArtistAlbumAndTrackKeepTheirWireShape() {
        val track = golden<TrackResponse>(trackJson)
        assertEquals(4_000_000_001L, track.id)
        assertEquals(5_000_000_000L, track.sizeBytes)
        assertEquals("1999-03", track.releaseDate)
        assertEquals(listOf("Artist", "Guest"), track.artists)
        assertEquals(listOf("4", "8"), track.artistIds)
        assertEquals("4", track.albumArtistId)
        golden<TrackPage>("""{"items":[$trackJson],"count":1,"total":4000000002,"limit":10,"offset":0}""")
        golden<AlbumSummaryResponse>(albumJson)
        golden<AlbumPage>("""{"items":[$albumJson],"count":1,"total":1,"limit":10,"offset":0}""")
        golden<AlbumDetailsResponse>("""{"id":"17","name":"Album","artist":"Artist","year":1999,
            "genre":null,"trackCount":1,"durationSeconds":180,"tracks":[$trackJson],"releaseDate":"1999-03","artistId":"4"}""")
        golden<ArtistSummaryResponse>(artistJson)
        golden<ArtistPage>("""{"items":[$artistJson],"count":1,"total":1,"limit":10,"offset":0}""")
        golden<ArtistDetailsResponse>("""{"id":"4","name":"Artist","tracks":[$trackJson],
            "albumCount":1,"albums":[$albumJson]}""")
        val popular = """{"trackId":4000000001,"title":"Трек","artist":"Artist","album":"Album","completedListens":5000000000}"""
        golden<PopularTrackResponse>(popular)
        golden<PopularTracksResponse>("""{"tracks":[$popular]}""")
        golden<AvailableLibraryResponse>("""{"id":1,"name":"Library"}""")
        golden<GenreResponse>(genreJson)
        golden<GenreListResponse>("""{"items":[$genreJson],"count":1}""")
        golden<VideoResponse>(videoJson)
        golden<VideoPage>("""{"items":[$videoJson],"limit":10,"offset":0,"hasMore":false}""")
    }

    @Test
    fun trackDefaultsAndRequiredFieldsAreCompatible() {
        val old = json.parseToJsonElement(trackJson).jsonObject - "artists" - "albumId" - "artistIds" - "albumArtistId"
        assertEquals(null, json.decodeFromString<TrackResponse>(JsonObject(old).toString()).albumId)
        assertEquals(listOf("Artist"), json.decodeFromString<TrackResponse>(JsonObject(old).toString()).artists)
        val missingArtist = JsonObject(old + ("artist" to JsonNull))
        assertEquals(emptyList(), json.decodeFromString<TrackResponse>(missingArtist.toString()).artists)
        assertFailsWith<SerializationException> {
            json.decodeFromString<TrackResponse>(JsonObject(old - "title").toString())
        }
        assertEquals("su.nnedition.kord.api.module.track.TrackResponse", TrackResponse::class.java.name)
    }

    @Test
    fun searchFavoritesAndLyricsKeepTheirWireShape() {
        golden<SearchResponse>("""{"query":"Трек","offset":0,"totalHits":4000000002,"tracks":[$trackJson]}""")
        golden<RandomTrackResponse>("""{"items":[$trackJson],"count":1}""")
        golden<SimilarTrackPage>("""{"artist":null,"items":[$trackJson],"count":1}""")
        golden<TopTrackPage>("""{"artist":"Artist","items":[$trackJson],"count":1}""")
        golden<FavoriteAlbumPage>("""{"items":[$albumJson],"count":1,"total":1,"limit":10,"offset":0}""")
        golden<FavoriteArtistPage>("""{"items":[$artistJson],"count":1,"total":1,"limit":10,"offset":0}""")
        golden<FavoriteTrackPage>("""{"items":[$trackJson],"count":1,"total":1,"limit":10,"offset":0}""")
        val lyric = """{"startMs":5000000000,"text":"Строка песни"}"""
        golden<TrackLyricLineResponse>(lyric)
        golden<TrackLyricsResponse>("""{"offsetMillis":-250,"lines":[$lyric]}""")
    }

    @Test
    fun libraryBookmarksAndRatingsKeepTheirWireShape() {
        golden<KordinatorLibraryEntry>(entryJson)
        assertEquals(KordinatorLibraryEntry(9, "directory", "Folder"),
            json.decodeFromString<KordinatorLibraryEntry>("""{"id":9,"type":"directory","name":"Folder"}"""))
        golden<KordinatorLibraryFolder>("""{"id":1,"name":"Library"}""")
        golden<KordinatorDirectoryContents>("""{"id":5,"name":"Root","folderId":1,"parentId":null,
            "offset":0,"limit":10,"hasMore":false,"entries":[$entryJson]}""")
        golden<BookmarkResponse>(bookmarkJson)
        golden<BookmarkPage>("""{"items":[$bookmarkJson],"count":1}""")
        golden<SetBookmarkRequest>("""{"positionMillis":5000000000,"comment":null}""")
        assertEquals(SetBookmarkRequest(5_000_000_000L),
            json.decodeFromString<SetBookmarkRequest>("""{"positionMillis":5000000000}"""))
        golden<AlbumRatingResponse>("""{"rating":null}""")
        golden<TrackRatingResponse>("""{"rating":4}""")
        golden<SetTrackRatingRequest>("""{"rating":0}""")
    }

    @Test
    fun playlistsKeepDefaultsVisibilityAndOrderedTrackIds() {
        golden<TrackSummaryResponse>(playlistTrackJson)
        val other = """{"id":7,"title":"Second","artist":null,"album":null,"durationSeconds":35,
            "artists":[],"artistIds":[],"albumId":null,"albumArtistId":null}"""
        val response = golden<PlaylistResponse>("""{"id":11,"name":"Мой плейлист",
            "createdAt":"2026-01-01T00:00:00Z","updatedAt":"2026-01-02T00:00:00Z",
            "visibility":"PRIVATE","description":null,"trackIds":[4000000001,7,4000000001],
            "tracks":[$playlistTrackJson,$other,$playlistTrackJson]}""")
        assertEquals(listOf(4_000_000_001L, 7L, 4_000_000_001L), response.trackIds)
        assertEquals(response.trackIds, response.tracks.map { it.id })
        golden<PlaylistSummaryResponse>("""{"id":11,"name":"Мой плейлист",
            "createdAt":"2026-01-01T00:00:00Z","updatedAt":"2026-01-02T00:00:00Z",
            "trackCount":3,"visibility":"PRIVATE","description":null}""")
        golden<PlaylistReadersResponse>("""{"userIds":[4,8]}""")
        golden<SetPlaylistReadersRequest>("""{"userIds":[8,4]}""")
        golden<SavePlaylistRequest>("""{"name":"Мой плейлист","trackIds":[],"visibility":"PRIVATE","description":null}""")
        assertEquals(SavePlaylistRequest("Мой плейлист"),
            json.decodeFromString<SavePlaylistRequest>("""{"name":"Мой плейлист"}"""))
    }
}
