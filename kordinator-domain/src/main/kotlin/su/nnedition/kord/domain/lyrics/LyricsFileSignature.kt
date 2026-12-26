package su.nnedition.kord.domain.lyrics

/** Сигнатура сопутствующего файла текста песни. */
data class LyricsFileSignature(val modifiedAtMillis: Long, val sizeBytes: Long)
