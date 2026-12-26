package su.nnedition.kord.dao.lyrics

import javax.sql.DataSource
import su.nnedition.kord.domain.lyrics.LyricsFileSignature
import su.nnedition.kord.repository.lyrics.LyricsMetadataRepository

/** Сохраняет сведения о наличии сопутствующего файла и его сигнатуре без хранения текста песни. */
class LyricsMetadataDao(private val dataSource: DataSource) : LyricsMetadataRepository {
    override fun replaceAll(signatures: Map<Int, LyricsFileSignature>) {
        dataSource.connection.use { connection ->
            connection.autoCommit = false
            try {
                connection.createStatement().use { it.executeUpdate("DELETE FROM track_lyrics") }
                connection.prepareStatement(
                    "INSERT INTO track_lyrics (media_file_id, sidecar_modified, sidecar_size) VALUES (?, ?, ?)",
                ).use { statement ->
                    signatures.forEach { (trackId, signature) ->
                        statement.setInt(1, trackId)
                        statement.setLong(2, signature.modifiedAtMillis)
                        statement.setLong(3, signature.sizeBytes)
                        statement.addBatch()
                    }
                    if (signatures.isNotEmpty()) statement.executeBatch()
                }
                connection.commit()
            } catch (failure: Exception) {
                connection.rollback()
                throw failure
            }
        }
    }

    override fun hasLyrics(trackId: Int): Boolean = dataSource.connection.use { connection ->
        connection.prepareStatement("SELECT 1 FROM track_lyrics WHERE media_file_id = ?").use {
            it.setInt(1, trackId)
            it.executeQuery().use { rows -> rows.next() }
        }
    }
}
