package com.example.rtmp.data

import android.content.Context
import androidx.core.content.edit

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class AppLanguage(val tag: String) { ZH("zh"), EN("en") }

class AppSettings(context: Context) {

    private val prefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)

    fun themeMode(): ThemeMode = prefs.getString(KEY_THEME, null)
        ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
        ?: ThemeMode.SYSTEM

    fun saveThemeMode(mode: ThemeMode) {
        prefs.edit { putString(KEY_THEME, mode.name) }
    }

    fun batteryTipDismissed(): Boolean = prefs.getBoolean(KEY_BATTERY_TIP_DISMISSED, false)

    fun setBatteryTipDismissed(dismissed: Boolean) {
        prefs.edit { putBoolean(KEY_BATTERY_TIP_DISMISSED, dismissed) }
    }

    fun language(): AppLanguage = prefs.getString(KEY_LANGUAGE, null)
        ?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() }
        ?: AppLanguage.ZH

    fun saveLanguage(language: AppLanguage) {
        prefs.edit { putString(KEY_LANGUAGE, language.name) }
    }

    fun localeInitialized(): Boolean = prefs.getBoolean(KEY_LOCALE_INIT, false)

    fun markLocaleInitialized() {
        prefs.edit { putBoolean(KEY_LOCALE_INIT, true) }
    }

    private companion object {
        const val KEY_THEME = "theme_mode"
        const val KEY_BATTERY_TIP_DISMISSED = "battery_tip_dismissed"
        const val KEY_LANGUAGE = "app_language"
        const val KEY_LOCALE_INIT = "locale_initialized"
    }
}
