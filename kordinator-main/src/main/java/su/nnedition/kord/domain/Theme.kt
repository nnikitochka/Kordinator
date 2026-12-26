package su.nnedition.kord.domain

import kotlinx.serialization.Serializable

/**
 * Содержит идентификатор и название темы.
 */
@Serializable
data class Theme @JvmOverloads constructor(
    val id: String,
    val name: String,
    val parent: String? = null
)
