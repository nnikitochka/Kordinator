package su.nnedition.kord.service.settings

interface SettingsMailAccess {
    fun getSmtpServer(): String?
    fun setSmtpServer(server: String?)
    fun getSmtpPort(): String?
    fun setSmtpPort(port: String?)
    fun getSmtpEncryption(): String?
    fun setSmtpEncryption(encryption: String?)
    fun getSmtpUser(): String?
    fun setSmtpUser(user: String?)
    fun getSmtpPassword(): String?
    fun setSmtpPassword(password: String?)
    fun getSmtpFrom(): String?
    fun setSmtpFrom(from: String?)
    fun isCaptchaEnabled(): Boolean
    fun setCaptchaEnabled(enabled: Boolean)
    fun getRecaptchaSiteKey(): String?
    fun setRecaptchaSiteKey(key: String?)
    fun getRecaptchaSecretKey(): String?
    fun setRecaptchaSecretKey(key: String?)
}
