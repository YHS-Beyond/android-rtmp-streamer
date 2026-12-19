package com.example.rtmp.ui.components

import android.hardware.camera2.CaptureRequest
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.rtmp.R
import com.example.rtmp.StreamController
import com.example.rtmp.stream.AntiBanding
import com.example.rtmp.stream.DeviceCapabilities
import com.example.rtmp.stream.StreamConfig
import com.example.rtmp.stream.StreamOptions
import com.example.rtmp.stream.VideoSourceType
import com.example.rtmp.ui.PickerOption
import com.example.rtmp.ui.PickerState
import com.example.rtmp.util.formatBitrate

@Composable
internal fun VideoCard(
    config: StreamConfig,
    capabilities: DeviceCapabilities?,
    projectionGranted: Boolean,
    streaming: Boolean,
    controller: StreamController,
    onSelectVideoSource: (VideoSourceType) -> Unit,
    bitrateRange: IntRange,
    recommendedBitrate: Int,
    onEditBitrate: () -> Unit,
    onPicker: (PickerState) -> Unit,
) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(stringResource(R.string.section_video), Modifier.weight(1f))
            Switch(
                checked = config.videoEnabled,
                onCheckedChange = controller::setVideoEnabled,
                enabled = !streaming,
            )
        }
        if (!config.videoEnabled) {
            return@SectionCard
        }

        val sources = VideoSourceType.entries.filter {
            it != VideoSourceType.CAMERA_FRONT || !capabilities?.front.isNullOrEmpty()
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            sources.forEachIndexed { index, type ->
                SegmentedButton(
                    selected = config.videoSource == type,
                    onClick = { onSelectVideoSource(type) },
                    enabled = !streaming,
                    shape = SegmentedButtonDefaults.itemShape(index, sources.size),
                ) { Text(sourceLabel(type), style = MaterialTheme.typography.labelMedium) }
            }
        }
        if (streaming) {
            Text(
                stringResource(R.string.streaming_lock_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
        if (config.videoSource == VideoSourceType.SCREEN && !projectionGranted) {
            Text(
                stringResource(R.string.screen_needs_projection),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
        Spacer(Modifier.height(4.dp))

        val resolutions = capabilities?.let { StreamOptions.resolutions(it, config.videoSource) }.orEmpty()
        val current = resolutions.firstOrNull { it.width == config.width && it.height == config.height }
        // Camera frames are rotated into portrait; a screen size is shown exactly as it is encoded.
        val portrait = config.videoSource != VideoSourceType.SCREEN
        val resolutionPicker = if (capabilities != null) {
            val badgeMax = stringResource(R.string.resolution_badge_max)
            val badgeDefault = stringResource(R.string.resolution_badge_default)
            val defaultSize = StreamOptions.defaultResolution(capabilities, config.videoSource)
            PickerState(
                title = stringResource(R.string.label_resolution),
                subtitle = stringResource(
                    R.string.resolution_subtitle,
                    capabilities.encoder.maxWidth,
                    capabilities.encoder.maxHeight,
                ),
                options = resolutions.map { size ->
                    PickerOption(
                        label = size.label(portrait),
                        trailing = size.ratioLabel(),
                        badge = when {
                            size == resolutions.first() -> badgeMax
                            size == defaultSize -> badgeDefault
                            else -> null
                        },
                        selected = size.width == config.width && size.height == config.height,
                        onSelect = { controller.setResolution(size.width, size.height, size.maxFps) },
                    )
                },
            )
        } else {
            null
        }
        ValueRow(
            stringResource(R.string.label_resolution),
            current?.label(portrait) ?: "${config.outputWidth}×${config.outputHeight}",
            enabled = !streaming && resolutionPicker != null,
        ) { resolutionPicker?.let(onPicker) }

        val fpsChoices = current?.let { size ->
            capabilities?.let { StreamOptions.fpsChoices(size, it) }
        }.orEmpty()
        val fpsPicker = PickerState(
            title = stringResource(R.string.label_fps),
            subtitle = current?.let { stringResource(R.string.fps_subtitle, it.maxFps) },
            options = fpsChoices.map { fps ->
                PickerOption(
                    label = stringResource(R.string.fps_value, fps),
                    selected = fps == config.fps,
                    onSelect = { controller.setFps(fps) },
                )
            },
        )
        ValueRow(
            stringResource(R.string.label_fps),
            stringResource(R.string.fps_value, config.fps),
            enabled = !streaming && fpsChoices.isNotEmpty(),
        ) { onPicker(fpsPicker) }

        if (config.videoSource != VideoSourceType.SCREEN) {
            val modes = capabilities?.antiBandingModes.orEmpty()
            val choices = buildList {
                add(AntiBanding.AUTO)
                if (CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_50HZ in modes) add(AntiBanding.HZ50)
                if (CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_60HZ in modes) add(AntiBanding.HZ60)
            }
            val antiBandingPicker = PickerState(
                title = stringResource(R.string.label_anti_banding),
                subtitle = stringResource(R.string.anti_banding_subtitle),
                options = choices.map { mode ->
                    PickerOption(
                        label = antiBandingLabel(mode),
                        selected = config.antiBanding == mode,
                        onSelect = { controller.setAntiBanding(mode) },
                    )
                },
            )
            ValueRow(
                stringResource(R.string.label_anti_banding),
                antiBandingLabel(config.antiBanding),
                enabled = !streaming,
            ) { onPicker(antiBandingPicker) }
        }

        ValueRow(
            stringResource(R.string.label_video_bitrate),
            formatBitrate(config.videoBitrate.toLong()),
            onClick = onEditBitrate,
        )
        Text(
            stringResource(
                R.string.bitrate_range_hint,
                formatBitrate(bitrateRange.first.toLong()),
                formatBitrate(bitrateRange.last.toLong()),
                formatBitrate(recommendedBitrate.toLong()),
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}

@Composable
private fun sourceLabel(type: VideoSourceType): String = when (type) {
    VideoSourceType.CAMERA_BACK -> stringResource(R.string.source_camera_back)
    VideoSourceType.CAMERA_FRONT -> stringResource(R.string.source_camera_front)
    VideoSourceType.SCREEN -> stringResource(R.string.source_screen)
}

@Composable
private fun antiBandingLabel(mode: AntiBanding): String = when (mode) {
    AntiBanding.AUTO -> stringResource(R.string.anti_banding_auto)
    AntiBanding.HZ50 -> stringResource(R.string.anti_banding_50)
    AntiBanding.HZ60 -> stringResource(R.string.anti_banding_60)
}
