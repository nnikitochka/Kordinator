package su.nnedition.kord.domain

/**
 * Перечисление источников обложек. Каждое значение определяет способ
 * сканирования обложек и предпочтительный тип источника.
 */
enum class CoverArtSource {
    FILE_TAG, TAG_FILE, FILE, TAG
}
