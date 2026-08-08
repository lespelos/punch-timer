package io.github.lespelos.punchtimer.ui.settings

import android.app.Activity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

fun currentLanguageTag(): String? = AppCompatDelegate.getApplicationLocales().toLanguageTags().ifEmpty { null }

fun applyLanguage(
    activity: Activity,
    languageTag: String?,
) {
    val locales =
        if (languageTag == null) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(languageTag)
        }
    AppCompatDelegate.setApplicationLocales(locales)
    activity.recreate()
}
