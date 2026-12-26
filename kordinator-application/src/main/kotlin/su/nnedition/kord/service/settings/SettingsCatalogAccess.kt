package su.nnedition.kord.service.settings

import su.nnedition.kord.domain.CoverArtSource

interface SettingsCatalogAccess {
    fun getIndexString(): String
    fun setIndexString(value: String?)
    fun getIgnoredArticles(): String
    fun getIgnoredArticlesAsArray(): Array<String>
    fun setIgnoredArticles(value: String?)
    fun getUploadsFolder(): String
    fun setUploadsFolder(value: String?)
    fun getGenreSeparators(): String
    fun setGenreSeparators(value: String?)
    fun getShortcuts(): String
    fun getShortcutsAsArray(): Array<String>
    fun setShortcuts(value: String?)
    fun getMusicFileTypes(): String
    fun setMusicFileTypes(value: String?)
    fun getMusicFileTypesSet(): Set<String>
    fun getVideoFileTypes(): String
    fun setVideoFileTypes(value: String?)
    fun getVideoFileTypesSet(): Set<String>
    fun getCoverArtFileTypes(): String
    fun setCoverArtFileTypes(value: String?)
    fun getCoverArtFileTypesSet(): Set<String>
    fun getCoverArtSource(): CoverArtSource
    fun setCoverArtSource(source: CoverArtSource)
    fun getCoverArtConcurrency(): Int
    fun setCoverArtConcurrency(value: Int?)
    fun getCoverArtQuality(): Int
    fun setCoverArtQuality(value: Int?)
}
