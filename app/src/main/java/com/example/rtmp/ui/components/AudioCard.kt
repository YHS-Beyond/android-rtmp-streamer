package com.example.rtmp.ui.components

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.rtmp.R
import com.example.rtmp.StreamController
import com.example.rtmp.stream.DeviceCapabilities
import com.example.rtmp.stream.StreamConfig
import com.example.rtmp.stream.StreamOptions
import com.example.rtmp.ui.PickerOption
import com.example.rtmp.ui.PickerState
import com.example.rtmp.util.formatBitrate

/** Fallbacks used before device capabilities are probed. */
private val DEFAULT_SAMPLE_RATES = listOf(48_000, 44_100)
private val DEFAULT_AUDIO_BITRATES = listOf(64_000, 96_000, 128_000, 160_000, 192_000, 256_000)

@Composable
internal fun AudioCard(
    config: StreamConfig,
    capabilities: DeviceCapabilities?,
    streaming: Boolean,
    projectionGranted: Boolean,
    controller: StreamController,
    onPicker: (PickerState) -> Unit,
) {
    var advanced by remember { mutableStateOf(false) }
    val sampleRates = capabilities?.let { StreamOptions.audioSampleRates(it) } ?: DEFAULT_SAMPLE_RATES
    val stereoSizes = capabilities?.let { StreamOptions.stereoChoices(it) } ?: listOf(false, true)
    val audioBitrates = capabilities?.let { StreamOptions.audioBitrates(it) } ?: DEFAULT_AUDIO_BITRATES
    val stereoLabel = stringResource(R.string.channels_stereo)
    val monoLabel = stringResource(R.string.channels_mono)

    SectionCard {
        SectionTitle(stringResource(R.string.section_audio))

        AudioToggleRow(
            label = stringResource(R.string.label_internal_audio),
            enabled = config.audio.internalEnabled,
            volume = config.audio.internalVolume,
            switchEnabled = !streaming || projectionGranted,
            onToggle = { on ->
                controller.setAudioToggles(config.audio.copy(internalEnabled = on))
            },
            onVolume = { volume ->
                controller.setAudioToggles(config.audio.copy(internalVolume = volume))
            },
        )
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Text(
                stringResource(R.string.internal_audio_unsupported),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
        if (streaming && !projectionGranted) {
            Text(
                stringResource(R.string.streaming_internal_needs_projection),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
        AudioToggleRow(
            label = stringResource(R.string.label_microphone),
            enabled = config.audio.micEnabled,
            volume = config.audio.micVolume,
            switchEnabled = true,
            onToggle = { on -> controller.setAudioToggles(config.audio.copy(micEnabled = on)) },
            onVolume = { volume -> controller.setAudioToggles(config.audio.copy(micVolume = volume)) },
        )
        TextButton(onClick = { advanced = !advanced }, contentPadding = PaddingValues(0.dp)) {
            Icon(
                imageVector = if (advanced) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
            )
            Text(stringResource(R.string.audio_advanced))
        }
        if (!advanced) return@SectionCard

        val sampleRatePicker = PickerState(
            title = stringResource(R.string.label_sample_rate),
            subtitle = stringResource(R.string.sample_rate_subtitle),
            options = sampleRates.map { rate ->
                PickerOption(
                    label = stringResource(R.string.khz_value, rate / 1000),
                    selected = rate == config.sampleRate,
                    onSelect = {
                        controller.setAudioFormat(rate, config.stereo, config.audioBitrate)
                    },
                )
            },
        )
        ValueRow(
            stringResource(R.string.label_sample_rate),
            stringResource(R.string.khz_value, config.sampleRate / 1000),
            enabled = !streaming,
        ) { onPicker(sampleRatePicker) }

        val channelPicker = PickerState(
            title = stringResource(R.string.label_channels),
            subtitle = stringResource(R.string.channels_warning),
            options = stereoSizes.map { stereo ->
                PickerOption(
                    label = if (stereo) stereoLabel else monoLabel,
                    selected = stereo == config.stereo,
                    onSelect = {
                        controller.setAudioFormat(config.sampleRate, stereo, config.audioBitrate)
                    },
                )
            },
        )
        ValueRow(
            stringResource(R.string.label_channels),
            if (config.stereo) stereoLabel else monoLabel,
            enabled = !streaming,
        ) { onPicker(channelPicker) }

        val audioBitratePicker = PickerState(
            title = stringResource(R.string.label_audio_bitrate),
            subtitle = stringResource(R.string.audio_bitrate_subtitle),
            options = audioBitrates.map { bitrate ->
                PickerOption(
                    label = formatBitrate(bitrate.toLong()),
                    selected = bitrate == config.audioBitrate,
                    onSelect = {
                        controller.setAudioFormat(config.sampleRate, config.stereo, bitrate)
                    },
                )
            },
        )
        ValueRow(
            stringResource(R.string.label_audio_bitrate),
            formatBitrate(config.audioBitrate.toLong()),
            enabled = !streaming,
        ) { onPicker(audioBitratePicker) }
    }
}

@Composable
private fun AudioToggleRow(
    label: String,
    enabled: Boolean,
    volume: Float,
    switchEnabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onVolume: (Float) -> Unit,
) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.outline,
            )
            Switch(checked = enabled, onCheckedChange = onToggle, enabled = switchEnabled)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Slider(
                value = volume,
                onValueChange = onVolume,
                valueRange = 0f..2f,
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "${(volume * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(44.dp),
            )
        }
    }
}
