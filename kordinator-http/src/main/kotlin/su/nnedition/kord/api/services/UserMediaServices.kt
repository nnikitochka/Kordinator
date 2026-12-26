package su.nnedition.kord.api.services

import su.nnedition.kord.service.CatalogShareService
import su.nnedition.kord.service.FavoriteService
import su.nnedition.kord.service.TrackNoteService
import su.nnedition.kord.service.UserPlaylistService
import su.nnedition.kord.service.UserRatingService

class UserMediaServices(
    val playlists: UserPlaylistService? = null,
    val favorites: FavoriteService? = null,
    val ratings: UserRatingService? = null,
    val notes: TrackNoteService? = null,
    val shares: CatalogShareService? = null,
)
