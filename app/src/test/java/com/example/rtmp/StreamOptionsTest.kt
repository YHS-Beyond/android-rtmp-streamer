package com.example.rtmp

import com.example.rtmp.stream.AudioCaps
import com.example.rtmp.stream.AudioRouter
import com.example.rtmp.stream.AudioToggles
import com.example.rtmp.stream.AudioMode
import com.example.rtmp.stream.DeviceCapabilities
import com.example.rtmp.stream.EncoderCaps
import com.example.rtmp.stream.StreamConfig
import com.example.rtmp.stream.StreamOptions
import com.example.rtmp.stream.VideoSize
import com.example.rtmp.stream.VideoSourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamOptionsTest {

    private val caps = DeviceCapabilities(
        back = listOf(
            VideoSize(3840, 2160, 30),
            VideoSize(1920, 1080, 60),
            VideoSize(1280, 720, 60),
            VideoSize(640, 480, 30),
        ),
        front = listOf(VideoSize(1920, 1080, 30), VideoSize(1280, 720, 30)),
        screen = listOf(VideoSize(2400, 1080, 60)),
        encoder = EncoderCaps(1920, 1080, 60, 500_000..12_000_000),
        audio = AudioCaps(listOf(44_100, 48_000), 2, 64_000..256_000),
    )

    @Test
    fun `resolutions drop sizes the encoder cannot handle`() {
        val result = StreamOptions.resolutions(caps, VideoSourceType.CAMERA_BACK)
        assertEquals(listOf(1920 to 1080, 1280 to 720, 640 to 480), result.map { it.width to it.height })
    }

    @Test
    fun `default resolution is the largest at most 1080p`() {
        val result = StreamOptions.defaultResolution(caps, VideoSourceType.CAMERA_BACK)
        assertEquals(1920, result.width)
        assertEquals(1080, result.height)
    }

    @Test
    fun `fps choices are capped by resolution and encoder`() {
        assertEquals(
            listOf(15, 24, 25, 30, 50, 60),
            StreamOptions.fpsChoices(VideoSize(1280, 720, 60), caps),
        )
        assertEquals(listOf(15, 24, 25, 30), StreamOptions.fpsChoices(VideoSize(3840, 2160, 30), caps))
    }

    @Test
    fun `bitrate range covers the whole encoder range`() {
        val range = StreamOptions.bitrateRange(caps)
        assertEquals(500_000, range.first)
        assertEquals(12_000_000, range.last)
        val recommended = StreamConfig.recommendedBitrate(1920, 1080, 30)
        assertTrue(range.contains(recommended))
    }

    @Test
    fun `audio options come from encoder capabilities`() {
        assertEquals(listOf(48_000, 44_100), StreamOptions.audioSampleRates(caps))
        assertEquals(listOf(64_000, 96_000, 128_000, 160_000, 192_000, 256_000), StreamOptions.audioBitrates(caps))
        assertEquals(listOf(false, true), StreamOptions.stereoChoices(caps))
    }

    @Test
    fun `audio mode follows the two toggles`() {
        assertEquals(AudioMode.MIX, AudioRouter.modeFor(AudioToggles(true, 1f, true, 1f)))
        assertEquals(AudioMode.INTERNAL, AudioRouter.modeFor(AudioToggles(true, 1f, false, 1f)))
        assertEquals(AudioMode.MIC, AudioRouter.modeFor(AudioToggles(false, 1f, true, 1f)))
        assertEquals(AudioMode.NONE, AudioRouter.modeFor(AudioToggles(false, 1f, false, 1f)))
    }

    @Test
    fun `screen default stays portrait when both orientations are offered`() {
        val mixed = caps.copy(
            screen = listOf(
                VideoSize(2800, 1280, 60),
                VideoSize(1280, 2800, 60),
                VideoSize(2100, 960, 60),
                VideoSize(960, 2100, 60),
            ),
            encoder = EncoderCaps(7680, 7680, 60, 500_000..20_000_000),
        )
        val size = StreamOptions.defaultResolution(mixed, VideoSourceType.SCREEN)
        assertTrue(size.height > size.width)
    }
}
