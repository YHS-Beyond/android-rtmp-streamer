package com.example.rtmp.data

import android.content.Context
import androidx.core.content.edit
import com.example.rtmp.stream.AudioToggles
import com.example.rtmp.stream.AntiBanding
import com.example.rtmp.stream.StreamConfig
import com.example.rtmp.stream.VideoSourceType

/** Persists the stream configuration between launches. */
class ConfigStore(context: Context) {

    private val prefs = context.getSharedPreferences("stream_config", Context.MODE_PRIVATE)

    fun load(): StreamConfig {
        val defaults = StreamConfig()
        return StreamConfig(
            serverUrl = prefs.getString(KEY_SERVER, defaults.serverUrl).orEmpty(),
            streamKey = prefs.getString(KEY_KEY, defaults.streamKey).orEmpty(),
            videoEnabled = prefs.getBoolean(KEY_VIDEO, defaults.videoEnabled),
            videoSource = prefs.getString(KEY_SOURCE, null)
                ?.let { runCatching { VideoSourceType.valueOf(it) }.getOrNull() }
                ?: defaults.videoSource,
            width = prefs.getInt(KEY_WIDTH, defaults.width),
            height = prefs.getInt(KEY_HEIGHT, defaults.height),
            fps = prefs.getInt(KEY_FPS, defaults.fps),
            videoBitrate = prefs.getInt(KEY_VIDEO_BITRATE, defaults.videoBitrate),
            antiBanding = prefs.getString(KEY_ANTIBANDING, null)
                ?.let { runCatching { AntiBanding.valueOf(it) }.getOrNull() }
                ?: defaults.antiBanding,
            audio = AudioToggles(
                internalEnabled = prefs.getBoolean(KEY_INTERNAL, defaults.audio.internalEnabled),
                internalVolume = prefs.getFloat(KEY_INTERNAL_VOLUME, defaults.audio.internalVolume),
                micEnabled = prefs.getBoolean(KEY_MIC, defaults.audio.micEnabled),
                micVolume = prefs.getFloat(KEY_MIC_VOLUME, defaults.audio.micVolume),
            ),
            sampleRate = prefs.getInt(KEY_SAMPLE_RATE, defaults.sampleRate),
            stereo = prefs.getBoolean(KEY_STEREO, defaults.stereo),
            audioBitrate = prefs.getInt(KEY_AUDIO_BITRATE, defaults.audioBitrate),
            retries = prefs.getInt(KEY_RETRIES, defaults.retries),
        )
    }

    fun save(config: StreamConfig) {
        prefs.edit {
            putString(KEY_SERVER, config.serverUrl)
            putString(KEY_KEY, config.streamKey)
            putBoolean(KEY_VIDEO, config.videoEnabled)
            putString(KEY_SOURCE, config.videoSource.name)
            putInt(KEY_WIDTH, config.width)
            putInt(KEY_HEIGHT, config.height)
            putInt(KEY_FPS, config.fps)
            putInt(KEY_VIDEO_BITRATE, config.videoBitrate)
            putString(KEY_ANTIBANDING, config.antiBanding.name)
            putBoolean(KEY_INTERNAL, config.audio.internalEnabled)
            putFloat(KEY_INTERNAL_VOLUME, config.audio.internalVolume)
            putBoolean(KEY_MIC, config.audio.micEnabled)
            putFloat(KEY_MIC_VOLUME, config.audio.micVolume)
            putInt(KEY_SAMPLE_RATE, config.sampleRate)
            putBoolean(KEY_STEREO, config.stereo)
            putInt(KEY_AUDIO_BITRATE, config.audioBitrate)
            putInt(KEY_RETRIES, config.retries)
        }
    }

    private companion object {
        const val KEY_SERVER = "server"
        const val KEY_KEY = "key"
        const val KEY_VIDEO = "video_enabled"
        const val KEY_SOURCE = "video_source"
        const val KEY_WIDTH = "width"
        const val KEY_HEIGHT = "height"
        const val KEY_FPS = "fps"
        const val KEY_VIDEO_BITRATE = "video_bitrate"
        const val KEY_ANTIBANDING = "anti_banding"
        const val KEY_INTERNAL = "internal_enabled"
        const val KEY_INTERNAL_VOLUME = "internal_volume"
        const val KEY_MIC = "mic_enabled"
        const val KEY_MIC_VOLUME = "mic_volume"
        const val KEY_SAMPLE_RATE = "sample_rate"
        const val KEY_STEREO = "stereo"
        const val KEY_AUDIO_BITRATE = "audio_bitrate"
        const val KEY_RETRIES = "retries"
    }
}
