package su.nnedition.kord.dao

internal object AlbumDaoSql {
    const val INSERT_COLUMNS = "path, name, artist, song_count, duration, year, genre, play_count, last_played, comment, " +
        "created, last_scanned, present, folder_id, mb_release_id"
    const val QUERY_COLUMNS = "id, $INSERT_COLUMNS"
}
