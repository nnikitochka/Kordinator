package su.nnedition.kord.api.module.admin.user

import kotlinx.serialization.Serializable

@Serializable
data class SetUserEnabledRequest(val enabled: Boolean)
