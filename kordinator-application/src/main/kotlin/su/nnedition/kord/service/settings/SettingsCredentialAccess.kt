package su.nnedition.kord.service.settings

interface SettingsCredentialAccess {
    fun getEncryptionPassword(): String?
    fun setEncryptionPassword(password: String?)
    fun getEncryptionSalt(): String?
    fun setEncryptionSalt(salt: String?)
    fun getDecodablePasswordEncoder(): String
    fun setDecodablePasswordEncoder(encoder: String?)
    fun getNonDecodablePasswordEncoder(): String
    fun setNonDecodablePasswordEncoder(encoder: String?)
    fun getPreferNonDecodablePasswords(): Boolean
    fun setPreferNonDecodablePasswords(preference: Boolean)
}
