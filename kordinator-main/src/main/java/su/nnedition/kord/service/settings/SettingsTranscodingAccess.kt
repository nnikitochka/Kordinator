package su.nnedition.kord.service.settings

interface SettingsTranscodingAccess {
    fun getDownsamplingCommand(): String
    fun setDownsamplingCommand(command: String?)
    fun getHlsCommand(): String
    fun setHlsCommand(command: String?)
    fun getVideoImageCommand(): String
    fun setVideoImageCommand(command: String?)
    fun getSubtitlesExtractionCommand(): String
    fun setSubtitlesExtractionCommand(command: String?)
}
