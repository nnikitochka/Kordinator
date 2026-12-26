package su.nnedition.kord.domain

/** По этому ключу сканер находит запись album при чтении тегов. */
data class AlbumKey(val folderId: Int, val artist: String, val name: String) {
    companion object {
        fun owner(albumArtist: String?, artist: String?): String? =
            albumArtist?.trim()?.takeIf(String::isNotEmpty) ?: artist?.trim()?.takeIf(String::isNotEmpty)

        fun from(file: MediaFile): AlbumKey? {
            val name = file.albumName?.takeUnless { it.isBlank() } ?: return null
            val artist = owner(file.albumArtist, file.artist).orEmpty()
            return AlbumKey(file.folderId ?: return null, artist, name)
        }
    }
}
