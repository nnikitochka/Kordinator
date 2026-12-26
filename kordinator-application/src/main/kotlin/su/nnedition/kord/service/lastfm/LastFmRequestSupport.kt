package su.nnedition.kord.service.lastfm

import su.nnedition.kord.domain.MediaFile

internal const val LAST_FM_API_KEY = "ece4499898a9440896dfdce5dab26bbf"

internal fun MediaFile.lastFmArtistName(): String? = when {
    isAlbum || isFile -> albumArtist ?: artist
    else -> name
}
