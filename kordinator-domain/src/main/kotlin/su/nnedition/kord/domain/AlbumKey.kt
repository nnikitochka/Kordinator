package su.nnedition.kord.domain

/** По этому ключу сканер находит запись album при чтении тегов. */
data class AlbumKey(val folderId: Int, val artist: String, val name: String) {
    companion object {
        fun from(file: MediaFile): AlbumKey? {
            val name = file.albumName?.takeUnless { it.isBlank() } ?: return null
            val artist = file.albumArtist?.trim()?.ifEmpty { null } ?: file.artist?.trim().orEmpty()
            return AlbumKey(file.folderId ?: return null, artist, name)
        }
    }
}
