package su.nnedition.kord.api.module.admin.settings

import kotlinx.serialization.Serializable

@Serializable
data class DlnaSettingsResponse(val enabled: Boolean, val serverName: String, val baseLanUrl: String)
