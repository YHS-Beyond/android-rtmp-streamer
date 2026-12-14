package com.example.rtmp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.rtmp.R
import com.example.rtmp.StreamController
import com.example.rtmp.stream.StreamConfig
import com.example.rtmp.stream.StreamOptions
import com.example.rtmp.stream.StreamState
import com.example.rtmp.stream.VideoSourceType
import com.example.rtmp.ui.components.AudioCard
import com.example.rtmp.ui.components.AudioStatusCard
import com.example.rtmp.ui.components.PreviewCard
import com.example.rtmp.ui.components.ServerCard
import com.example.rtmp.ui.components.VideoCard

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StreamScreen(
    controller: StreamController,
    projectionGranted: Boolean,
    batteryExempt: Boolean,
    batteryTipDismissed: Boolean,
    onDismissBatteryTip: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onStartRequested: () -> Unit,
    onStopRequested: () -> Unit,
    onSelectVideoSource: (VideoSourceType) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val config by controller.config.collectAsStateWithLifecycle()
    val capabilities by controller.capabilities.collectAsStateWithLifecycle()
    val capabilitiesFailed by controller.capabilitiesFailed.collectAsStateWithLifecycle()
    val state by controller.state.collectAsStateWithLifecycle()
    val stats by controller.stats.collectAsStateWithLifecycle()

    var picker by remember { mutableStateOf<PickerState?>(null) }
    var showBitrateSheet by remember { mutableStateOf(false) }
    val bitrateRange = capabilities?.let { StreamOptions.bitrateRange(it) } ?: DEFAULT_BITRATE_RANGE
    val recommendedBitrate = StreamConfig.recommendedBitrate(config.width, config.height, config.fps)
        .coerceAtMost(bitrateRange.last)
    val streaming = state.isActive
    val imeVisible = WindowInsets.isImeVisible

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name), fontWeight = FontWeight.SemiBold) },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            Icons.Filled.Settings,
                            contentDescription = stringResource(R.string.action_settings),
                        )
                    }
                },
            )
        },
        bottomBar = {
            if (imeVisible) return@Scaffold
            Column(Modifier.padding(16.dp).navigationBarsPadding()) {
                Button(
                    onClick = if (streaming) onStopRequested else onStartRequested,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    shape = RoundedCornerShape(27.dp),
                    colors = if (streaming) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                ) {
                    Text(
                        stringResource(if (streaming) R.string.action_stop else R.string.action_start),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (capabilitiesFailed) {
                Text(
                    stringResource(R.string.capabilities_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelMedium,
                )
            }

            if (!batteryExempt && !batteryTipDismissed) {
                BatteryWarningCard(onOpenBatterySettings, onDismissBatteryTip)
            }

            if (config.videoEnabled) {
                PreviewCard(config, state, stats, controller)
            } else {
                AudioStatusCard(config, state, stats)
            }

            ServerCard(config, state, streaming, controller)

            VideoCard(
                config = config,
                capabilities = capabilities,
                projectionGranted = projectionGranted,
                streaming = streaming,
                controller = controller,
                onSelectVideoSource = onSelectVideoSource,
                bitrateRange = bitrateRange,
                recommendedBitrate = recommendedBitrate,
                onEditBitrate = { showBitrateSheet = true },
                onPicker = { picker = it },
            )

            AudioCard(
                config = config,
                capabilities = capabilities,
                streaming = streaming,
                projectionGranted = projectionGranted,
                controller = controller,
                onPicker = { picker = it },
            )

            Spacer(Modifier.height(4.dp))
        }
    }

    picker?.let { current ->
        ModalBottomSheet(onDismissRequest = { picker = null }) {
            PickerSheetContent(current) { picker = null }
        }
    }

    if (showBitrateSheet) {
        BitrateSheet(
            bitrate = config.videoBitrate,
            range = bitrateRange,
            recommended = recommendedBitrate,
            onBitrate = controller::setVideoBitrate,
            onDismiss = {
                showBitrateSheet = false
                controller.reprepareIfIdle()
            },
        )
    }
}

/** True while a session is connected or trying to connect. */
private val StreamState.isActive: Boolean
    get() = this is StreamState.Connecting || this is StreamState.Live ||
        this is StreamState.Reconnecting

private val DEFAULT_BITRATE_RANGE = 200_000..20_000_000

@Composable
private fun BatteryWarningCard(
    onOpenBatterySettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Warning, contentDescription = null)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.battery_warning_title),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    stringResource(R.string.battery_warning_body),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton(onClick = onOpenBatterySettings) {
                Text(stringResource(R.string.battery_warning_action))
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(R.string.battery_warning_dismiss),
                )
            }
        }
    }
}
