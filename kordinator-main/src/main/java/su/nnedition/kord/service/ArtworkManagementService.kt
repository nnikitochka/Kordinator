package su.nnedition.kord.service

interface ArtworkManagementService {
    fun setDirectoryArtwork(directoryId: Int, bytes: ByteArray): StoredArtwork
    fun setTrackEmbeddedArtwork(trackId: Int, bytes: ByteArray): EmbeddedArtworkResult
}
