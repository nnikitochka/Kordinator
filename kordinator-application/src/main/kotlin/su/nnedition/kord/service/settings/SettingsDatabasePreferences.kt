package su.nnedition.kord.service.settings

import java.nio.file.Path
import su.nnedition.kord.runtime.RuntimeConfiguration
import su.nnedition.kord.runtime.config.RuntimeDefaults
import su.nnedition.kord.service.SettingsEnvironment

/** Управляет настроенными параметрами подключения к базе данных, используемыми средой выполнения. */
internal class SettingsDatabasePreferences(
    private val values: SettingsValueStore,
    private val home: Path,
) : SettingsDatabaseAccess {
    override fun getDatabaseDriver(): String? = values.getString(RuntimeConfiguration.DATABASE_DRIVER_KEY, null)
    override fun setDatabaseDriver(driver: String?) = values.setProperty(RuntimeConfiguration.DATABASE_DRIVER_KEY, driver)
    override fun getDatabaseUrl(): String? = values.getString(RuntimeConfiguration.DATABASE_URL_KEY, null)
    override fun setDatabaseUrl(url: String?) = values.setProperty(RuntimeConfiguration.DATABASE_URL_KEY, url)
    override fun getDatabaseUsername(): String? = values.getString(RuntimeConfiguration.DATABASE_USERNAME_KEY, null)
    override fun setDatabaseUsername(username: String?) = values.setProperty(RuntimeConfiguration.DATABASE_USERNAME_KEY, username)
    override fun getDatabasePassword(): String? = values.getString(RuntimeConfiguration.DATABASE_PASSWORD_KEY, null)
    override fun setDatabasePassword(password: String?) = values.setProperty(RuntimeConfiguration.DATABASE_PASSWORD_KEY, password)
    override fun getDatabaseJNDIName(): String? = values.getString(RuntimeConfiguration.DATABASE_JNDI_NAME_KEY, null)
    override fun setDatabaseJNDIName(name: String?) = values.setProperty(RuntimeConfiguration.DATABASE_JNDI_NAME_KEY, name)
    override fun getDatabaseMysqlVarcharMaxlength(): Int = values.getInt(
        RuntimeConfiguration.DATABASE_MIGRATION_MYSQL_VARCHAR_LIMIT_KEY,
        DEFAULT_MYSQL_VARCHAR_MAXLENGTH,
    )
    override fun setDatabaseMysqlVarcharMaxlength(maxlength: Int) = values.setProperty(RuntimeConfiguration.DATABASE_MIGRATION_MYSQL_VARCHAR_LIMIT_KEY, maxlength)

    override fun usesBuiltInDatabase(): Boolean {
        val defaults = RuntimeDefaults.properties(home)
        val url = getDatabaseUrl()
        return getDatabaseJNDIName() == null &&
            (url == defaults[RuntimeConfiguration.DATABASE_URL_KEY] || url == SettingsEnvironment.getDefaultJDBCUrl(home)) &&
            getDatabaseUsername() == defaults[RuntimeConfiguration.DATABASE_USERNAME_KEY] &&
            getDatabasePassword() == defaults[RuntimeConfiguration.DATABASE_PASSWORD_KEY]
    }

    override fun resetDatabaseToDefault() {
        setDatabaseDriver(null)
        setDatabasePassword(null)
        setDatabaseUrl(null)
        setDatabaseUsername(null)
        setDatabaseJNDIName(null)
        setDatabaseMysqlVarcharMaxlength(DEFAULT_MYSQL_VARCHAR_MAXLENGTH)
    }

    private companion object {
        const val DEFAULT_MYSQL_VARCHAR_MAXLENGTH = 384
    }
}
