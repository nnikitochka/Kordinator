package su.nnedition.kord.domain

import kotlinx.serialization.Serializable

/**
 * Contains the ID and name for a theme.
 */
@Serializable
data class Theme @JvmOverloads constructor(
    val id: String,
    val name: String,
    val parent: String? = null
)
