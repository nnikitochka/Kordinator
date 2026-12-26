package su.nnedition.kord.api.services

import su.nnedition.kord.service.ArtworkManagementService
import su.nnedition.kord.service.ArtworkSearchService
import su.nnedition.kord.service.KtorCoreMediaCatalogService
import su.nnedition.kord.service.SearchService
import su.nnedition.kord.service.lastfm.LastFmService
import su.nnedition.kord.service.lyrics.TrackLyricsService

class CatalogServices(
    val media: KtorCoreMediaCatalogService? = null,
    val search: SearchService? = null,
    val genreSeparators: String = ";",
    val topSongs: LastFmService? = null,
    val lyrics: TrackLyricsService? = null,
    val artworkSearch: ArtworkSearchService? = null,
    val artworkManagement: ArtworkManagementService? = null,
)
