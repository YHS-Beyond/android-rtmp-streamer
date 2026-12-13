package com.example.rtmp.stream

import android.media.projection.MediaProjection
import android.os.Build
import com.pedro.encoder.input.sources.audio.AudioSource
import com.pedro.encoder.input.sources.audio.InternalAudioSource
import com.pedro.encoder.input.sources.audio.MicrophoneSource
import com.pedro.encoder.input.sources.audio.MixAudioSource
import com.pedro.encoder.input.sources.audio.NoAudioSource

object AudioRouter {
    /** AudioPlaybackCapture (device audio) exists from Android 10. */
    private val supportsInternalAudio = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    fun modeFor(toggles: AudioToggles): AudioMode = when {
        toggles.internalEnabled && toggles.micEnabled -> AudioMode.MIX
        toggles.internalEnabled -> AudioMode.INTERNAL
        toggles.micEnabled -> AudioMode.MIC
        else -> AudioMode.NONE
    }
    fun needsProjection(toggles: AudioToggles): Boolean {
        val mode = modeFor(toggles)
        return mode == AudioMode.INTERNAL || mode == AudioMode.MIX
    }
    /**
     * Falls back to a silent source when device audio is requested but the projection
     * permission has not been granted yet, so the video preview can still start.
     */
    fun sourceFor(toggles: AudioToggles, mediaProjection: MediaProjection?): AudioSource {
        val mode = modeFor(toggles)
        return when {
            mode == AudioMode.MIX && mediaProjection != null && supportsInternalAudio ->
                MixAudioSource(mediaProjection)
            mode == AudioMode.INTERNAL && mediaProjection != null && supportsInternalAudio ->
                InternalAudioSource(mediaProjection)
            mode == AudioMode.MIC -> MicrophoneSource()
            (mode == AudioMode.MIX || mode == AudioMode.INTERNAL) && toggles.micEnabled ->
                MicrophoneSource()
            else -> NoAudioSource()
        }
    }
    fun applyVolumes(source: AudioSource, toggles: AudioToggles) {
        when (source) {
            is MixAudioSource -> {
                if (supportsInternalAudio) {
                    source.microphoneVolume = toggles.micVolume
                    source.internalVolume = toggles.internalVolume
                }
            }
            is MicrophoneSource -> source.microphoneVolume = toggles.micVolume
            is InternalAudioSource -> if (supportsInternalAudio) {
                source.internalVolume = toggles.internalVolume
            }
        }
    }
}
