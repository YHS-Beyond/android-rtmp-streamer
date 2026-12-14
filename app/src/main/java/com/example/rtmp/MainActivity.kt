package com.example.rtmp

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.Context
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.content.pm.ActivityInfo
import android.app.LocaleManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.os.LocaleList
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.activity.viewModels
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.WindowCompat
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.rtmp.data.ThemeMode
import com.example.rtmp.data.AppSettings
import com.example.rtmp.service.StreamService
import com.example.rtmp.stream.AudioRouter
import com.example.rtmp.stream.RtmpEngine
import com.example.rtmp.stream.StreamState
import com.example.rtmp.stream.VideoSourceType
import com.example.rtmp.util.messageRes
import com.example.rtmp.util.text
import com.example.rtmp.ui.AppRoot
import com.example.rtmp.ui.theme.RTMPTheme
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val viewModel: StreamViewModel by viewModels()
    private val controller get() = viewModel.controller
    private var appliedLocaleTag: String? = null

    override fun attachBaseContext(newBase: Context) {
        // Android 13+ uses the system per-app language (Settings → App → Language).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            super.attachBaseContext(newBase)
            return
        }
        val tag = AppSettings(newBase).language().tag
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(newBase.resources.configuration)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.setLocale(locale)
        } else {
            @Suppress("DEPRECATION")
            config.locale = locale
        }
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    private var service: StreamService? = null
    private var engine: RtmpEngine? = null
    private var bound = false
    private var pendingStart = false

    private var batteryExempt by mutableStateOf(false)
    private var notificationsEnabled by mutableStateOf(false)
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        if (hasCapturePermissions()) {
            controller.reprepareIfIdle()
        }
        if (pendingStart && hasCapturePermissions()) {
            pendingStart = false
            requestStart()
        }
    }

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data
        val granted = result.resultCode == RESULT_OK && data != null &&
            service?.startScreenCapture(result.resultCode, data) == true
        if (granted) {
            controller.reprepareIfIdle()
            if (pendingStart) {
                pendingStart = false
                startStream()
            }
        } else {
            pendingStart = false
            toast(getString(R.string.toast_projection_cancelled))
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val localBinder = binder as? StreamService.LocalBinder ?: return
            bound = true
            service = localBinder.service
            engine = localBinder.engine
            controller.attach(localBinder.engine)
            if (hasCapturePermissions()) controller.reprepareIfIdle()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            bound = false
            service = null
            engine = null
            controller.detach()
        }
    }

    @SuppressLint("SourceLockedOrientationActivity")
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_RTMP)
        super.onCreate(savedInstanceState)
        ensureDefaultAppLocale()
        appliedLocaleTag = currentLocaleTag()
        enableEdgeToEdge()
        applySystemBarAppearance()
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                controller.state.collect { state ->
                    updateKeepScreenOn(state)
                }
            }
        }

        setContent {
            RTMPTheme(themeMode = viewModel.themeMode) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val projectionGranted by controller.projectionAvailable.collectAsStateWithLifecycle()
                    AppRoot(
                        controller = controller,
                        themeMode = viewModel.themeMode,
                        onThemeMode = { mode ->
                            viewModel.selectThemeMode(mode)
                            applySystemBarAppearance()
                        },
                        projectionGranted = projectionGranted,
                        batteryExempt = batteryExempt,
                        batteryTipDismissed = viewModel.batteryTipDismissed,
                        onDismissBatteryTip = viewModel::dismissBatteryTip,
                        language = viewModel.language,
                        onLanguage = { value ->
                            viewModel.selectLanguage(value)
                            recreate()
                        },
                        notificationsEnabled = notificationsEnabled,
                        onOpenNotificationSettings = ::openNotificationSettings,
                        onStartRequested = ::requestStart,
                        onStopRequested = { controller.stop() },
                        onSelectVideoSource = controller::setVideoSource,
                        onOpenBatterySettings = ::openBatterySettings,
                    )
                }
            }
        }

        if (!hasCapturePermissions()) permissionLauncher.launch(requiredPermissions())
    }

    override fun onStart() {
        super.onStart()
        startService(Intent(this, StreamService::class.java))
        bindService(Intent(this, StreamService::class.java), connection, BIND_AUTO_CREATE)
    }

    override fun onResume() {
        super.onResume()
        syncLocaleAfterChange()
        batteryExempt = isIgnoringBatteryOptimizations()
        notificationsEnabled = NotificationManagerCompat.from(this).areNotificationsEnabled()
        applySystemBarAppearance()
    }

    /** Status/navigation bar icon colour must follow the in-app theme, not only the system one. */
    private fun applySystemBarAppearance() {
        val dark = when (viewModel.themeMode) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM ->
                resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                    Configuration.UI_MODE_NIGHT_YES
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }

    override fun onStop() {
        super.onStop()
        if (bound) {
            unbindService(connection)
            bound = false
        }
        controller.detach()
        service = null
        engine = null
    }

    private fun requestStart() {
        val config = controller.config.value
        config.validationError()?.let {
            toast(getString(it.messageRes()))
            return
        }
        if (!hasCapturePermissions()) {
            pendingStart = true
            permissionLauncher.launch(requiredPermissions())
            return
        }
        val needsProjection = AudioRouter.needsProjection(config.audio) ||
            (config.videoEnabled && config.videoSource == VideoSourceType.SCREEN)
        if (needsProjection && !controller.projectionAvailable.value) {
            pendingStart = true
            launchProjection()
            return
        }
        startStream()
    }

    private fun startStream() {
        val engine = engine ?: run {
            toast(getString(R.string.toast_service_not_ready))
            return
        }
        engine.setConfig(controller.config.value)
        if (!controller.start()) {
            val state = controller.state.value
            if (state is StreamState.Error) toast(state.reason.text(this))
        }
    }

    private fun launchProjection() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        projectionLauncher.launch(manager.createScreenCaptureIntent())
    }

    private fun updateKeepScreenOn(state: StreamState) {
        val streaming = state is StreamState.Live || state is StreamState.Connecting ||
            state is StreamState.Reconnecting
        val videoOn = controller.config.value.videoEnabled
        if (streaming && videoOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    @SuppressLint("BatteryLife")
    private fun openBatterySettings() {
        val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData("package:$packageName".toUri())
        val list = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData("package:$packageName".toUri())
        // Already exempt: nothing to grant, open the list so it can be changed back.
        val candidates = if (batteryExempt) listOf(list, details) else listOf(request, list, details)
        if (!openFirstAvailable(candidates)) toast(getString(R.string.toast_no_battery_settings))
    }

    private fun isIgnoringBatteryOptimizations(): Boolean {
        val power = getSystemService(PowerManager::class.java)
        return power.isIgnoringBatteryOptimizations(packageName)
    }

    /** First launch defaults to Chinese; afterwards the system per-app locale wins. */
    private fun ensureDefaultAppLocale() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val settings = AppSettings(this)
        if (settings.localeInitialized()) return
        val manager = getSystemService(LocaleManager::class.java) ?: return
        if (manager.applicationLocales.isEmpty) {
            manager.applicationLocales = LocaleList.forLanguageTags("zh")
        }
        settings.markLocaleInitialized()
    }

    private fun currentLocaleTag(): String {
        val configuration = resources.configuration
        val locale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            configuration.locales[0]
        } else {
            @Suppress("DEPRECATION")
            configuration.locale
        }
        return locale.toLanguageTag()
    }

    /** Some ROMs change the app locale without recreating the activity; do it ourselves. */
    private fun syncLocaleAfterChange() {
        val tag = currentLocaleTag()
        val previous = appliedLocaleTag
        if (previous == null || previous == tag) {
            appliedLocaleTag = tag
            return
        }
        appliedLocaleTag = tag
        recreate()
    }

    private fun openNotificationSettings() {
        val appSettings = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData("package:$packageName".toUri())
        }
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData("package:$packageName".toUri())
        if (!openFirstAvailable(listOf(appSettings, details))) {
            toast(getString(R.string.toast_no_notification_settings))
        }
    }

    private fun openFirstAvailable(intents: List<Intent>): Boolean {
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { startActivity(intent) }.isSuccess) return true
        }
        return false
    }

    private fun hasCapturePermissions(): Boolean = CAPTURE_PERMISSIONS.all {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun requiredPermissions(): Array<String> {
        val permissions = CAPTURE_PERMISSIONS.toMutableList()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions += Manifest.permission.POST_NOTIFICATIONS
        }
        if (Build.VERSION.SDK_INT >= SDK_LOCAL_NETWORK) {
            permissions += Manifest.permission.ACCESS_LOCAL_NETWORK
        }
        return permissions.toTypedArray()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private companion object {
        /** ACCESS_LOCAL_NETWORK does not exist yet on API 36 devices; only ask where it is real. */
        const val SDK_LOCAL_NETWORK = 37
        val CAPTURE_PERMISSIONS = arrayOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
        )
    }
}
