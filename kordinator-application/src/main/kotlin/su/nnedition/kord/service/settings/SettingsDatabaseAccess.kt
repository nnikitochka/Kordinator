package su.nnedition.kord.service.settings

interface SettingsDatabaseAccess {
    fun getDatabaseDriver(): String?
    fun setDatabaseDriver(driver: String?)
    fun getDatabaseUrl(): String?
    fun setDatabaseUrl(url: String?)
    fun getDatabaseUsername(): String?
    fun setDatabaseUsername(username: String?)
    fun getDatabasePassword(): String?
    fun setDatabasePassword(password: String?)
    fun getDatabaseJNDIName(): String?
    fun setDatabaseJNDIName(name: String?)
    fun getDatabaseMysqlVarcharMaxlength(): Int
    fun setDatabaseMysqlVarcharMaxlength(maxlength: Int)
    fun usesBuiltInDatabase(): Boolean
    fun resetDatabaseToDefault()
}
