package su.nnedition.kord.dao

internal object MediaFileDaoSql {
    const val INSERT_COLUMNS = "path, folder_id, type, format, title, album, artist, album_artist, disc_number, " +
        "track_number, year, genre, bit_rate, variable_bit_rate, duration, file_size, width, height, " +
        "parent_path, play_count, last_played, comment, created, changed, last_scanned, children_last_updated, present, " +
        "version, mb_release_id, mb_recording_id, release_date, artist_names, album_id"
    const val QUERY_COLUMNS = "id, $INSERT_COLUMNS"
    const val GENRE_COLUMNS = "name, song_count, album_count"
}
