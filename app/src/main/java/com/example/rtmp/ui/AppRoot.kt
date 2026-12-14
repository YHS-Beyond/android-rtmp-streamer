package com.example.rtmp.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.rtmp.StreamController
import com.example.rtmp.data.ThemeMode
import com.example.rtmp.stream.VideoSourceType

private const val SCREEN_MAIN = 0
private const val SCREEN_SETTINGS = 1

@Composable
fun AppRoot(
    controller: StreamController,
    themeMode: ThemeMode,
    onThemeMode: (ThemeMode) -> Unit,
    projectionGranted: Boolean,
    batteryExempt: Boolean,
    batteryTipDismissed: Boolean,
    onDismissBatteryTip: () -> Unit,
    notificationsEnabled: Boolean,
    onOpenNotificationSettings: () -> Unit,
    onStartRequested: () -> Unit,
    onStopRequested: () -> Unit,
    onSelectVideoSource: (VideoSourceType) -> Unit,
    onOpenBatterySettings: () -> Unit,
) {
    var screen by rememberSaveable { mutableStateOf(SCREEN_MAIN) }
    BackHandler(enabled = screen != SCREEN_MAIN) { screen = SCREEN_MAIN }

    when (screen) {
        SCREEN_SETTINGS -> AppSettingsScreen(
            themeMode = themeMode,
            onThemeMode = onThemeMode,
            batteryExempt = batteryExempt,
            notificationsEnabled = notificationsEnabled,
            onOpenBatterySettings = onOpenBatterySettings,
            onOpenNotificationSettings = onOpenNotificationSettings,
            onBack = { screen = SCREEN_MAIN },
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
