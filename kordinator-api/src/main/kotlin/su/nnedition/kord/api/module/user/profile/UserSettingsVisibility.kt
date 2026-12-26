package su.nnedition.kord.api.module.user.profile

import kotlinx.serialization.Serializable

@Serializable
data class UserSettingsVisibility(
    val trackNumberVisible: Boolean = false,
    val discNumberVisible: Boolean = false,
    val artistVisible: Boolean = true,
    val albumArtistVisible: Boolean = false,
    val albumVisible: Boolean = true,
    val genreVisible: Boolean = false,
    val yearVisible: Boolean = false,
    val bitRateVisible: Boolean = false,
    val durationVisible: Boolean = true,
    val formatVisible: Boolean = false,
    val fileSizeVisible: Boolean = false,
    val headerVisible: Boolean = false,
    val playCountVisible: Boolean = false,
    val lastPlayedVisible: Boolean = false,
    val createdVisible: Boolean = false,
    val changedVisible: Boolean = false,
    val lastScannedVisible: Boolean = false,
    val entryTypeVisible: Boolean = false,
)
