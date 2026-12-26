package su.nnedition.kord.dao

import java.sql.Connection
import java.sql.Timestamp
import java.time.Instant
import su.nnedition.kord.domain.ArtistCredits
import su.nnedition.kord.domain.ArtistNames

/** Использует транзакцию записи трека или миграции каталога. */
class TrackArtistWriter(private val connection: Connection) : AutoCloseable {
    private val lookup = connection.prepareStatement("SELECT id FROM artist WHERE folder_id = ? AND name = ?")
    private val create = connection.prepareStatement(
        "INSERT INTO artist (folder_id, name, last_scanned, present) VALUES (?, ?, ?, ?)"
    )
    private val remove = connection.prepareStatement("DELETE FROM media_file_artist WHERE track_id = ?")
    private val link = connection.prepareStatement(
        "INSERT INTO media_file_artist (track_id, artist_id, performer_order, album_owner) VALUES (?, ?, ?, ?)"
    )

    fun replace(trackId: Int, library: Int, credits: ArtistCredits?, present: Boolean) {
        remove.setInt(1, trackId)
        remove.executeUpdate()
        if (credits != null) {
            insert(trackId, credits) { name -> artistId(library, name, present) }
            flush()
        }
    }

    private var pending = 0

    private fun flush() {
        if (pending == 0) return
        link.executeBatch()
        pending = 0
    }

    private inline fun insert(trackId: Int, credits: ArtistCredits, resolve: (String) -> Int) {
        for (name in credits.names) {
            link.setInt(1, trackId)
            link.setInt(2, resolve(name))
            link.setObject(3, credits.performers.indexOf(name).takeIf { it >= 0 })
            link.setBoolean(4, name == credits.albumOwner)
            link.addBatch()
            if (++pending >= 500) flush()
        }
    }

    private fun artistId(library: Int, name: String, present: Boolean): Int {
        lookup.setInt(1, library)
        lookup.setString(2, name)
        lookup.executeQuery().use { if (it.next()) return it.getInt(1) }
        create.setInt(1, library)
        create.setString(2, name)
        create.setTimestamp(3, Timestamp.from(Instant.EPOCH))
        create.setBoolean(4, present)
        create.executeUpdate()
        return lookup.executeQuery().use { check(it.next()); it.getInt(1) }
    }

    fun backfill() {
        val ids = mutableMapOf<Pair<Int, String>, Int>()
        connection.prepareStatement(
            "SELECT id, folder_id, artist_names, artist, album, album_artist, present FROM media_file " +
                "WHERE type IN ('MUSIC', 'AUDIOBOOK') ORDER BY id"
        ).use { statement ->
            statement.fetchSize = 500
            statement.executeQuery().use { rows ->
                while (rows.next()) {
                    val credits = ArtistCredits.from(
                        ArtistNames.decode(rows.getString("artist_names")), rows.getString("artist"),
                        rows.getString("album"), rows.getString("album_artist"),
                    )
                    val folder = rows.getInt("folder_id")
                    insert(rows.getInt("id"), credits) { name ->
                        ids.getOrPut(folder to name) { artistId(folder, name, rows.getBoolean("present")) }
                    }
                }
            }
        }
        flush()
        connection.createStatement().use { statement ->
            statement.executeUpdate(
                "UPDATE artist SET present = TRUE, album_count = (" +
                    "SELECT COUNT(DISTINCT m.album_id) FROM media_file_artist c JOIN media_file m ON m.id=c.track_id " +
                    "WHERE c.artist_id=artist.id AND c.album_owner AND m.present) " +
                    "WHERE EXISTS (SELECT 1 FROM media_file_artist c JOIN media_file m ON m.id=c.track_id " +
                    "WHERE c.artist_id=artist.id AND m.present)"
            )
        }
    }

    override fun close() {
        link.close()
        remove.close()
        create.close()
        lookup.close()
    }
}
