package com.example.rtmp.ui

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.core.net.toUri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.example.rtmp.StreamController
import com.example.rtmp.R
import com.example.rtmp.data.ThemeMode
import com.example.rtmp.data.AppLanguage
import com.example.rtmp.stream.VideoSourceType

private const val SCREEN_MAIN = 0
private const val SCREEN_SETTINGS = 1
private const val SCREEN_LANGUAGE = 2
private const val SCREEN_THEME = 3

@Composable
fun AppRoot(
    controller: StreamController,
    themeMode: ThemeMode,
    onThemeMode: (ThemeMode) -> Unit,
    projectionGranted: Boolean,
    batteryExempt: Boolean,
    batteryTipDismissed: Boolean,
    onDismissBatteryTip: () -> Unit,
    language: AppLanguage,
    onLanguage: (AppLanguage) -> Unit,
    notificationsEnabled: Boolean,
    onOpenNotificationSettings: () -> Unit,
    onStartRequested: () -> Unit,
    onStopRequested: () -> Unit,
    onSelectVideoSource: (VideoSourceType) -> Unit,
    onOpenBatterySettings: () -> Unit,
) {
    var screen by rememberSaveable { mutableStateOf(SCREEN_MAIN) }
    val context = LocalContext.current
    val openLanguage: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val intent = Intent(Settings.ACTION_APP_LOCALE_SETTINGS)
                .setData("package:${context.packageName}".toUri())
            val opened = runCatching { context.startActivity(intent) }.isSuccess
            if (!opened) screen = SCREEN_LANGUAGE
        } else {
            screen = SCREEN_LANGUAGE
        }
    }
    BackHandler(enabled = screen == SCREEN_SETTINGS) { screen = SCREEN_MAIN }

    when (screen) {
        SCREEN_SETTINGS -> AppSettingsScreen(
            themeMode = themeMode,
            batteryExempt = batteryExempt,
            notificationsEnabled = notificationsEnabled,
            onOpenBatterySettings = onOpenBatterySettings,
            onOpenNotificationSettings = onOpenNotificationSettings,
            onOpenLanguage = openLanguage,
            onOpenTheme = { screen = SCREEN_THEME },
            onBack = { screen = SCREEN_MAIN },
        )

        SCREEN_LANGUAGE -> SettingChoiceScreen(
            title = stringResource(R.string.settings_language),
            choices = listOf(
                SettingChoice(stringResource(R.string.language_zh), language == AppLanguage.ZH) {
                    onLanguage(AppLanguage.ZH)
                },
                SettingChoice(stringResource(R.string.language_en), language == AppLanguage.EN) {
                    onLanguage(AppLanguage.EN)
                },
            ),
            onBack = { screen = SCREEN_SETTINGS },
        )

        SCREEN_THEME -> SettingChoiceScreen(
            title = stringResource(R.string.settings_theme),
            choices = listOf(
                SettingChoice(stringResource(R.string.theme_light), themeMode == ThemeMode.LIGHT) {
                    onThemeMode(ThemeMode.LIGHT)
                },
                SettingChoice(stringResource(R.string.theme_dark), themeMode == ThemeMode.DARK) {
                    onThemeMode(ThemeMode.DARK)
                },
                SettingChoice(stringResource(R.string.theme_system), themeMode == ThemeMode.SYSTEM) {
                    onThemeMode(ThemeMode.SYSTEM)
                },
            ),
            onBack = { screen = SCREEN_SETTINGS },
        )

        SCREEN_MAIN -> StreamScreen(
            controller = controller,
            projectionGranted = projectionGranted,
            batteryExempt = batteryExempt,
            batteryTipDismissed = batteryTipDismissed,
            onDismissBatteryTip = onDismissBatteryTip,
            onOpenBatterySettings = onOpenBatterySettings,
            onStartRequested = onStartRequested,
            onStopRequested = onStopRequested,
            onSelectVideoSource = onSelectVideoSource,
            onOpenSettings = { screen = SCREEN_SETTINGS },
        )

        else -> error("Unknown screen: $screen")
    }
}
