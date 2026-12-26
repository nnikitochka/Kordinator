package su.nnedition.kord.service.settings

import java.util.regex.Pattern

interface SettingsOperationalAccess {
    fun getWelcomeTitle(): String?
    fun setWelcomeTitle(value: String?)
    fun getWelcomeSubtitle(): String?
    fun setWelcomeSubtitle(value: String?)
    fun getWelcomeMessage(): String?
    fun setWelcomeMessage(value: String?)
    fun getLoginMessage(): String?
    fun setLoginMessage(value: String?)
    fun getSessionDuration(): String
    fun setSessionDuration(value: String?)
    fun getIndexCreationInterval(): Int
    fun setIndexCreationInterval(value: Int)
    fun getIndexCreationHour(): Int
    fun setIndexCreationHour(value: Int)
    fun isFastCacheEnabled(): Boolean
    fun setFastCacheEnabled(value: Boolean)
    fun getFullScan(): Boolean
    fun setFullScan(value: Boolean?)
    fun getClearFullScanSettingAfterScan(): Boolean
    fun setClearFullScanSettingAfterScan(value: Boolean?)
    fun getTranscodeEstimateTimePadding(): Long
    fun setTranscodeEstimateTimePadding(value: Long?)
    fun getTranscodeEstimateBytePadding(): Long
    fun setTranscodeEstimateBytePadding(value: Long?)
    fun getDbBackupInterval(): Int
    fun setDbBackupInterval(value: Int)
    fun getDbBackupRetentionCount(): Int
    fun setDbBackupRetentionCount(value: Int)
    fun isGettingStartedEnabled(): Boolean
    fun setGettingStartedEnabled(value: Boolean)
    fun getSettingsChanged(): Long
    fun isOrganizeByFolderStructure(): Boolean
    fun setOrganizeByFolderStructure(value: Boolean)
    fun isSortAlbumsByYear(): Boolean
    fun setSortAlbumsByYear(value: Boolean)
    fun getIgnoreSymLinks(): Boolean
    fun setIgnoreSymLinks(value: Boolean)
    fun getExcludePatternString(): String?
    fun setExcludePatternString(value: String?)
    fun getExcludePattern(): Pattern?
}
