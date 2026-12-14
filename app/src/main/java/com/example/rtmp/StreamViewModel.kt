package com.example.rtmp

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.example.rtmp.data.AppSettings
import com.example.rtmp.data.AppLanguage
import com.example.rtmp.data.ThemeMode

/**
 * Survives configuration changes: owns the controller (and its coroutine scope) and the
 * in-memory theme selection, releasing both only when the activity is really gone.
 */
class StreamViewModel(application: Application) : AndroidViewModel(application) {

    val controller = StreamController(application)

    private val settings = AppSettings(application)

    var themeMode by mutableStateOf(settings.themeMode())
        private set

    var batteryTipDismissed by mutableStateOf(settings.batteryTipDismissed())
        private set

    var language by mutableStateOf(settings.language())
        private set

    fun selectThemeMode(mode: ThemeMode) {
        if (themeMode == mode) return
        themeMode = mode
        settings.saveThemeMode(mode)
    }

    fun dismissBatteryTip() {
        batteryTipDismissed = true
        settings.setBatteryTipDismissed(true)
    }

    fun selectLanguage(value: AppLanguage) {
        if (language == value) return
        language = value
        settings.saveLanguage(value)
    }

    override fun onCleared() {
        controller.release()
    }
}
