package com.example.rtmp.stream

/** Turns probed device capabilities into the choices shown in the UI. */
object StreamOptions {
    // 25/50 for 50 Hz (PAL) regions such as China and Europe; 30/60 for 60 Hz regions.
    private val FPS_CHOICES = listOf(15, 24, 25, 30, 50, 60)
    private val AUDIO_BITRATES = listOf(64_000, 96_000, 128_000, 160_000, 192_000, 256_000)
    private val PREFERRED_SAMPLE_RATES = listOf(44_100, 48_000)

    fun resolutions(caps: DeviceCapabilities, source: VideoSourceType): List<VideoSize> {
        val list = caps.resolutions(source).filter {
            it.width <= caps.encoder.maxWidth && it.height <= caps.encoder.maxHeight
        }
        return (list.ifEmpty { caps.resolutions(source) }).sortedByDescending { it.area }
    }

    fun defaultResolution(caps: DeviceCapabilities, source: VideoSourceType): VideoSize {
        val list = resolutions(caps, source)
        // Screen sizes come in both orientations; the default stays portrait, matching the UI.
        val candidates = if (source == VideoSourceType.SCREEN) {
            list.sortedBy { it.width > it.height }
        } else {
            list
        }
        return candidates.firstOrNull { minOf(it.width, it.height) <= 1080 }
            ?: candidates.firstOrNull()
            ?: VideoSize(1280, 720, 30)
    }

    fun fpsChoices(size: VideoSize, caps: DeviceCapabilities): List<Int> {
        val upper = minOf(size.maxFps, caps.encoder.maxFps)
        val choices = FPS_CHOICES.filter { it <= upper }
        return choices.ifEmpty { listOf(15, 24, 30).filter { it <= maxOf(upper, 15) } }
    }

    /** Full range the device can encode, so the slider is not artificially limited. */
    fun bitrateRange(caps: DeviceCapabilities): IntRange {
        val lower = maxOf(MIN_BITRATE, caps.encoder.bitrateRange.first)
        val upper = caps.encoder.bitrateRange.last.coerceAtLeast(lower + 500_000)
        return lower..upper
    }

    fun audioSampleRates(caps: DeviceCapabilities): List<Int> {
        val supported = caps.audio.sampleRates
        val filtered = PREFERRED_SAMPLE_RATES.filter { it in supported }
        return filtered.sortedDescending().ifEmpty { supported.take(1) }
    }

    fun audioBitrates(caps: DeviceCapabilities): List<Int> {
        val range = caps.audio.bitrateRange
        val filtered = AUDIO_BITRATES.filter { it in range }
        return filtered.ifEmpty { listOf(range.first.coerceIn(64_000, 128_000)) }
    }

    fun stereoChoices(caps: DeviceCapabilities): List<Boolean> =
        if (caps.audio.maxChannels >= 2) listOf(false, true) else listOf(false)

    private const val MIN_BITRATE = 200_000
}
