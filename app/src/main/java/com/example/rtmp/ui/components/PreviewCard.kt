package com.example.rtmp.ui.components

import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.rtmp.R
import com.example.rtmp.StreamController
import com.example.rtmp.stream.AudioMode
import com.example.rtmp.stream.AudioRouter
import com.example.rtmp.stream.AudioToggles
import com.example.rtmp.stream.LiveStats
import com.example.rtmp.stream.StreamConfig
import com.example.rtmp.stream.StreamState
import com.example.rtmp.util.formatBitrate
import com.example.rtmp.util.formatDuration

@Composable
internal fun PreviewCard(
    config: StreamConfig,
    state: StreamState,
    stats: LiveStats,
    controller: StreamController,
) {
    val ratio = config.outputWidth.toFloat() / config.outputHeight.toFloat()
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Card(
            modifier = Modifier.fillMaxWidth(if (ratio >= 1f) 1f else 0.62f),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = Color.Black),
        ) {
            Box(Modifier.fillMaxWidth().aspectRatio(ratio).background(Color.Black)) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        SurfaceView(context).apply {
                            holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: SurfaceHolder) {
                                    controller.attachPreview(holder.surface, width, height)
                                }

                                override fun surfaceChanged(
                                    holder: SurfaceHolder,
                                    format: Int,
                                    w: Int,
                                    h: Int,
                                ) {
                                    controller.attachPreview(holder.surface, w, h)
                                }

                                override fun surfaceDestroyed(holder: SurfaceHolder) {
                                    controller.detachPreview()
                                }
                            })
                        }
                    },
                )
                Row(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusChip(state)
                    TextChip(formatBitrate(stats.bitrateBps))
                }
                Row(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextChip(formatDuration(stats.durationMs))
                    TextChip(
                        stringResource(R.string.stat_dropped_frames, stats.droppedVideoFrames.toInt()),
                    )
                }
            }
        }
    }
}

@Composable
internal fun AudioStatusCard(config: StreamConfig, state: StreamState, stats: LiveStats) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.audio_only_title), fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    StatusChip(state)
                }
                Text(
                    stringResource(
                        R.string.audio_only_summary,
                        audioModeLabel(config.audio),
                        config.sampleRate / 1000,
                        if (config.stereo) {
                            stringResource(R.string.channels_stereo)
                        } else {
                            stringResource(R.string.channels_mono)
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(
                        R.string.audio_only_stats,
                        formatDuration(stats.durationMs),
                        formatBitrate(stats.bitrateBps),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.audio_only_screen_off_hint),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}

@Composable
internal fun audioModeLabel(audio: AudioToggles): String = when (AudioRouter.modeFor(audio)) {
    AudioMode.MIX -> stringResource(R.string.audio_mode_mix)
    AudioMode.INTERNAL -> stringResource(R.string.audio_mode_internal)
    AudioMode.MIC -> stringResource(R.string.audio_mode_mic)
    AudioMode.NONE -> stringResource(R.string.audio_mode_none)
}
