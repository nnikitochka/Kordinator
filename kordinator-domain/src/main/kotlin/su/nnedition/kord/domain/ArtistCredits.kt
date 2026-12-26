package su.nnedition.kord.domain

/** Один исполнитель может одновременно участвовать в треке и владеть альбомом. */
data class ArtistCredits(val performers: List<String>, val albumOwner: String?) {
    val names: Set<String> = buildSet {
        addAll(performers)
        albumOwner?.let(::add)
    }

    companion object {
        fun from(file: MediaFile): ArtistCredits = from(
            file.artists, file.artist, file.albumName, file.albumArtist
        )

        fun from(names: List<String>, artist: String?, album: String?, albumArtist: String?): ArtistCredits {
            val primary = artist?.trim()?.takeIf(String::isNotEmpty)
            val performers = names.map(String::trim).filter(String::isNotEmpty).distinct().ifEmpty { listOfNotNull(primary) }
            val owner = if (album.isNullOrBlank()) null else AlbumKey.owner(albumArtist, primary)
            return ArtistCredits(performers, owner)
        }
    }
}
