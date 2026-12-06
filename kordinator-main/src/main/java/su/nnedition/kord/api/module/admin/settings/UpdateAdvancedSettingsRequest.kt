package su.nnedition.kord.api.module.admin.settings

import kotlinx.serialization.Serializable

@Serializable
data class UpdateAdvancedSettingsRequest(
    val downloadLimit: Long, val uploadLimit: Long,
    val smtpServer: String, val smtpEncryption: String, val smtpPort: String,
    val smtpUser: String, val smtpFrom: String, val recaptchaSiteKey: String,
    val captchaEnabled: Boolean,
    val smtpPassword: String? = null, val recaptchaSecretKey: String? = null,
)
