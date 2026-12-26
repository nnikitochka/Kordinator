package su.nnedition.kord.service.settings

import java.util.Locale
import su.nnedition.kord.domain.Theme

interface SettingsPresentationAccess {
    fun getLocale(): Locale
    fun setLocale(locale: Locale)
    fun getThemeId(): String
    fun setThemeId(themeId: String?)
    fun getAvailableThemes(): Array<Theme>
    fun getAvailableLocales(): Array<Locale>
    fun getBrand(): String
}
