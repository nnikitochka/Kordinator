package su.nnedition.kord.domain

import kotlinx.serialization.Serializable

/**
 * Перечисление схем транскодирования. Транскодирование представляет собой
 * преобразование аудиопотока в поток с более низким битрейтом.
 */
@Serializable
enum class TranscodeScheme(
    /**
     * Возвращает максимальный битрейт для этой схемы транскодирования.
     * 
     * @return Максимальный битрейт для этой схемы транскодирования.
     */
    val maxBitRate: Int
) {
    OFF(0),
    MAX_32(32),
    MAX_40(40),
    MAX_48(48),
    MAX_56(56),
    MAX_64(64),
    MAX_80(80),
    MAX_96(96),
    MAX_112(112),
    MAX_128(128),
    MAX_160(160),
    MAX_192(192),
    MAX_224(224),
    MAX_256(256),
    MAX_320(320);

    /**
     * Возвращает наиболее строгую схему транскодирования (с наименьшим максимальным битрейтом).
     * 
     * @param other Другая схема транскодирования. Может быть `null`; в этом случае возвращается 'this'.
     * @return Наиболее строгая схема.
     */
    fun strictest(other: TranscodeScheme?): TranscodeScheme {
        if (other == null || other == OFF) {
            return this
        }

        if (this == OFF) return other

        return if (maxBitRate < other.maxBitRate) this else other
    }

    /**
     * Возвращает понятное человеку строковое представление объекта.
     * 
     * @return Понятное человеку строковое представление объекта.
     */
    override fun toString(): String {
        return if (this == OFF) "No limit"
        else "$maxBitRate Kbps"
    }

    companion object {
        /**
         * Возвращает константу перечисления, соответствующую указанному максимальному битрейту.
         * 
         * @param maxBitRate Максимальный битрейт.
         * @return Соответствующая константа перечисления или `null`, если она не найдена.
         */
        fun valueOf(maxBitRate: Int): TranscodeScheme? {
            for (scheme in entries) {
                if (scheme.maxBitRate == maxBitRate) {
                    return scheme
                }
            }
            return null
        }

        @JvmStatic
        fun fromMaxBitRate(maxBitRate: Int): TranscodeScheme? {
            for (transcodeScheme in entries) {
                if (maxBitRate == transcodeScheme.maxBitRate) {
                    return transcodeScheme
                }
            }
            return null
        }
    }
}
