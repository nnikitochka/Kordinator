package su.nnedition.kord.repository.media

import su.nnedition.kord.domain.CoverArt
import su.nnedition.kord.domain.CoverArt.EntityType

/** Доступ к сохранённым ссылкам на обложки и их акцентным цветам. */
interface CoverArtRepository {
    fun upsert(art: CoverArt)
    fun update(art: CoverArt): Int
    fun get(type: EntityType?, id: Int): CoverArt?
    fun getCoverArtWithoutAccentColor(): List<CoverArt>
    fun delete(type: EntityType?, id: Int)
    fun expunge()
}
