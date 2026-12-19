package com.example.rtmp.stream

import kotlin.math.abs

enum class VideoSourceType { CAMERA_BACK, CAMERA_FRONT, SCREEN }

enum class AudioMode { NONE, MIC, INTERNAL, MIX }

/** Camera anti-banding mode; 50 Hz for China/Europe, 60 Hz for the US/Japan. */
enum class AntiBanding { AUTO, HZ50, HZ60 }

data class AudioToggles(
    val internalEnabled: Boolean = true,
    val internalVolume: Float = 1f,
    val micEnabled: Boolean = false,
    val micVolume: Float = 1f,
) {
    val anyEnabled: Boolean get() = internalEnabled || micEnabled
}

/** A video size reported by the camera (landscape base size, as Camera2 returns it). */
data class VideoSize(val width: Int, val height: Int, val maxFps: Int = 30) {
    val area: Int get() = width * height

    /** Size as it appears in the stream: cameras stream portrait, screen capture uses the chosen canvas. */
    fun label(portrait: Boolean): String = if (portrait) "${height}×${width}" else "${width}×${height}"

    fun ratioLabel(): String {
        val g = gcd(width, height)
        return "${width / g}:${height / g}"
    }

    companion object {
        private fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, abs(a % b))
    }
}

sealed interface StreamState {
    data object Idle : StreamState
    data object Preparing : StreamState
    data object Previewing : StreamState
    data object Connecting : StreamState
    data class Live(val startedAtMillis: Long) : StreamState
    data class Reconnecting(val reason: String) : StreamState
    data class Error(val reason: StreamError) : StreamState
}

/** Typed failure reasons; mapped to localized text by the UI/service layer. */
sealed interface StreamError {
    data class Config(val reason: ConfigError) : StreamError
    data object ScreenNeedsProjection : StreamError
    data object VideoEncoderFailed : StreamError
    data object AudioEncoderFailed : StreamError
    data object PrepareFailed : StreamError
    data object StartFailed : StreamError
    data object AuthFailed : StreamError
    data object ProjectionStopped : StreamError
    data class Connection(val reason: String) : StreamError
    data class SourceSwitch(val reason: String?) : StreamError
    data class AudioSwitch(val reason: String?) : StreamError
}

data class LiveStats(
    val bitrateBps: Long = 0,
    val durationMs: Long = 0,
    val droppedVideoFrames: Long = 0,
)
