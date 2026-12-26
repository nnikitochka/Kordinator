package su.nnedition.kord.domain

import kotlinx.serialization.Serializable

/**
 * Перечисление вариантов аватаров.
 */
@Serializable
enum class AvatarScheme(
    val code: Int
) {
    /**
     * Аватар не должен отображаться.
     */
    NONE(-1),

    /**
     * Должен отображаться один из системных аватаров.
     */
    SYSTEM(0),

    /**
     * Должен отображаться пользовательский аватар.
     */
    CUSTOM(-2)
}