package su.nnedition.kord.service.search

/** Определяет сущность индекса Lucene, её поля поиска и коэффициенты значимости. */
enum class IndexType(private val fields: Array<String>, private val boosts: Map<String, Float>) {
    SONG(
        arrayOf(FieldNames.TITLE, FieldNames.ARTIST),
        mapOf(FieldNames.TITLE to 1.1F)
    ),
    ALBUM(
        arrayOf(FieldNames.ALBUM, FieldNames.ARTIST),
        mapOf(FieldNames.ALBUM to 1.1F)
    ),
    ALBUM_ID3(
        arrayOf(FieldNames.ALBUM, FieldNames.ARTIST),
        mapOf(FieldNames.ALBUM to 1.1F)
    ),
    ARTIST(
        arrayOf(FieldNames.ARTIST),
        emptyMap()
    ),
    ARTIST_ID3(
        arrayOf(FieldNames.ARTIST),
        emptyMap()
    ),
    LYRICS(
        arrayOf(FieldNames.LYRICS),
        emptyMap()
    );

    fun getBoosts(): Map<String, Float> = boosts

    fun getFields(): Array<String> = fields
}
