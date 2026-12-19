package com.example.rtmp.stream

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.media.MediaCodecList
import android.os.Build
import android.util.DisplayMetrics
import android.util.Size
import android.view.Display
import android.view.WindowManager
import com.pedro.encoder.input.sources.video.Camera2Source
import com.pedro.encoder.input.video.CameraHelper

data class EncoderCaps(
    val maxWidth: Int,
    val maxHeight: Int,
    val maxFps: Int,
    val bitrateRange: IntRange,
)

data class AudioCaps(
    val sampleRates: List<Int>,
    val maxChannels: Int,
    val bitrateRange: IntRange,
)

data class DeviceCapabilities(
    val back: List<VideoSize>,
    val front: List<VideoSize>,
    val screen: List<VideoSize>,
    val encoder: EncoderCaps,
    val audio: AudioCaps,
    val antiBandingModes: Set<Int> = emptySet(),
) {
    fun resolutions(source: VideoSourceType): List<VideoSize> = when (source) {
        VideoSourceType.CAMERA_BACK -> back
        VideoSourceType.CAMERA_FRONT -> front
        VideoSourceType.SCREEN -> screen
    }

    companion object {
        private const val VIDEO_MIME = "video/avc"
        private const val AUDIO_MIME = "audio/mp4a-latm"

        fun load(context: Context): DeviceCapabilities {
            val camera = runCatching { Camera2Source(context) }.getOrNull()
            val back = camera?.sizes(CameraHelper.Facing.BACK).orEmpty()
            val front = camera?.sizes(CameraHelper.Facing.FRONT).orEmpty()
            val encoder = probeVideoEncoder()
            val screen = screenSizes(context, encoder)
            return DeviceCapabilities(
                back = back,
                front = front,
                screen = screen,
                encoder = encoder,
                audio = probeAudioEncoder(),
                antiBandingModes = probeAntiBanding(context),
            )
        }

        /** CONTROL_AE_ANTIBANDING_MODE_* values the primary camera supports. */
        private fun probeAntiBanding(context: Context): Set<Int> = runCatching {
            val manager = context.getSystemService(CameraManager::class.java)
            val id = manager.cameraIdList.firstOrNull() ?: return emptySet()
            manager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.CONTROL_AE_AVAILABLE_ANTIBANDING_MODES)
                ?.toSet()
                ?: emptySet()
        }.getOrDefault(emptySet())

        private fun Camera2Source.sizes(facing: CameraHelper.Facing): List<VideoSize> =
            runCatching {
                getCameraResolutions(facing)
                    .filter { it.width % 2 == 0 && it.height % 2 == 0 && it.width > 0 && it.height > 0 }
                    .map { size -> VideoSize(size.width, size.height, maxFpsFor(size, facing)) }
                    .distinctBy { it.width to it.height }
                    .sortedByDescending { it.area }
            }.getOrDefault(emptyList())

        private fun Camera2Source.maxFpsFor(size: Size, facing: CameraHelper.Facing): Int =
            runCatching { getMaxSupportedFps(size, facing) }.getOrDefault(30).coerceIn(15, 120)

        private fun probeVideoEncoder(): EncoderCaps {
            var maxWidth = 1280
            var maxHeight = 720
            var maxFps = 30
            var minBitrate = 500_000
            var maxBitrate = 4_000_000
            for (info in MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos) {
                if (!info.isEncoder || !info.supportedTypes.contains(VIDEO_MIME)) continue
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !info.isHardwareAccelerated) continue
                val caps = runCatching {
                    info.getCapabilitiesForType(VIDEO_MIME).videoCapabilities
                }.getOrNull() ?: continue
                maxWidth = maxOf(maxWidth, caps.supportedWidths.upper)
                maxHeight = maxOf(maxHeight, caps.supportedHeights.upper)
                maxFps = maxOf(maxFps, caps.supportedFrameRates.upper.toInt())
                minBitrate = minOf(minBitrate, caps.bitrateRange.lower)
                maxBitrate = maxOf(maxBitrate, caps.bitrateRange.upper)
            }
            return EncoderCaps(maxWidth, maxHeight, maxFps, minBitrate..maxBitrate)
        }

        private fun probeAudioEncoder(): AudioCaps {
            var rates = mutableSetOf(44_100, 48_000)
            var maxChannels = 2
            var minBitrate = 64_000
            var maxBitrate = 256_000
            var found = false
            for (info in MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos) {
                if (!info.isEncoder || !info.supportedTypes.contains(AUDIO_MIME)) continue
                val caps = runCatching {
                    info.getCapabilitiesForType(AUDIO_MIME).audioCapabilities
                }.getOrNull() ?: continue
                found = true
                rates = if (rates.isEmpty()) caps.supportedSampleRates.toMutableSet()
                else rates.filter { it in caps.supportedSampleRates }.toMutableSet()
                maxChannels = minOf(maxChannels, caps.maxInputChannelCount)
                minBitrate = minOf(minBitrate, caps.bitrateRange.lower)
                maxBitrate = maxOf(maxBitrate, caps.bitrateRange.upper)
            }
            if (!found) rates = mutableSetOf(44_100, 48_000)
            return AudioCaps(
                sampleRates = rates.sortedDescending().ifEmpty { listOf(48_000) },
                maxChannels = maxChannels.coerceAtLeast(1),
                bitrateRange = minBitrate..maxBitrate,
            )
        }

        /**
         * Screen sizes in both orientations, so the stream can be framed for portrait or landscape
         * content regardless of how the phone is held when streaming starts. The encoded canvas is
         * fixed for the whole session: screen capture cannot change resolution without dropping the
         * MediaProjection token.
         */
        @Suppress("DEPRECATION")
        private fun screenSizes(context: Context, encoder: EncoderCaps): List<VideoSize> {
            val display = context.getSystemService(DisplayManager::class.java)
                ?.getDisplay(Display.DEFAULT_DISPLAY)
            val metrics = DisplayMetrics()
            if (display != null) {
                display.getRealMetrics(metrics)
            } else {
                val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
                wm.defaultDisplay.getRealMetrics(metrics)
            }
            val longSide = maxOf(metrics.widthPixels, metrics.heightPixels)
            val shortSide = minOf(metrics.widthPixels, metrics.heightPixels)
            return listOf(1f, 0.75f, 0.5f, 0.375f)
                .flatMap { scale ->
                    val long = (longSide * scale).toInt() / 2 * 2
                    val short = (shortSide * scale).toInt() / 2 * 2
                    listOf(VideoSize(long, short, 60), VideoSize(short, long, 60))
                }
                .filter { it.width in 2..encoder.maxWidth && it.height in 2..encoder.maxHeight }
                .distinctBy { it.width to it.height }
                .sortedByDescending { it.area }
        }
    }
}
