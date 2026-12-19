package com.example.rtmp

import com.example.rtmp.stream.AudioToggles
import com.example.rtmp.stream.ConfigError
import com.example.rtmp.stream.StreamConfig
import com.example.rtmp.stream.VideoSize
import com.example.rtmp.stream.VideoSourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamConfigTest {

    @Test
    fun `endpoint joins server and key with a single slash`() {
        assertEquals(
            "rtmp://host/live/abc",
            StreamConfig.buildEndpoint("rtmp://host/live/", "/abc"),
        )
    }

    @Test
    fun `endpoint keeps query string in key`() {
        assertEquals(
            "rtmp://host/live/stream?txSecret=1",
            StreamConfig.buildEndpoint("rtmp://host/live", "stream?txSecret=1"),
        )
    }

    @Test
    fun `endpoint returns server when key is blank`() {
        assertEquals("rtmp://host/live", StreamConfig.buildEndpoint(" rtmp://host/live ", "  "))
    }

    @Test
    fun `validation rejects non rtmp scheme`() {
        val error = StreamConfig(serverUrl = "http://host/live").validationError()
        assertEquals(ConfigError.BAD_SCHEME, error)
    }

    @Test
    fun `validation rejects blank server`() {
        assertEquals(ConfigError.MISSING_SERVER, StreamConfig().validationError())
        assertEquals(ConfigError.MISSING_SERVER, StreamConfig(serverUrl = "").validationError())
    }

    @Test
    fun `validation rejects the scheme alone`() {
        assertEquals(ConfigError.MISSING_SERVER, StreamConfig(serverUrl = "rtmp://").validationError())
        assertEquals(
            ConfigError.MISSING_SERVER,
            StreamConfig(serverUrl = "rtmp:///").validationError(),
        )
    }

    @Test
    fun `validation rejects a scheme other than rtmp`() {
        assertEquals(
            ConfigError.BAD_SCHEME,
            StreamConfig(serverUrl = "rtmps://host/live").validationError(),
        )
    }

    @Test
    fun `validation accepts an address typed after the scheme`() {
        assertNull(StreamConfig(serverUrl = "rtmp://192.168.1.172:1935/phone").validationError())
    }

    @Test
    fun `validation rejects whitespace inside the url`() {
        assertEquals(
            ConfigError.WHITESPACE,
            StreamConfig(serverUrl = "rtmp://host /live").validationError(),
        )
    }

    @Test
    fun `validation rejects video and audio both off`() {
        val config = StreamConfig(
            serverUrl = "rtmp://host/live",
            videoEnabled = false,
            audio = AudioToggles(internalEnabled = false, micEnabled = false),
        )
        assertEquals(ConfigError.NOTHING_ENABLED, config.validationError())
    }

    @Test
    fun `validation accepts video only`() {
        val config = StreamConfig(
            serverUrl = "rtmp://host/live",
            videoEnabled = true,
            audio = AudioToggles(internalEnabled = false, micEnabled = false),
        )
        assertNull(config.validationError())
    }

    @Test
    fun `recommended bitrate follows resolution and fps`() {
        assertEquals(2_765_000, StreamConfig.recommendedBitrate(1280, 720, 30))
        assertEquals(6_221_000, StreamConfig.recommendedBitrate(1920, 1080, 30))
    }

    @Test
    fun `camera streams portrait while screen uses the chosen canvas`() {
        val camera = StreamConfig(serverUrl = "rtmp://h/l", width = 1920, height = 1080)
        assertEquals(1080, camera.outputWidth)
        assertEquals(1920, camera.outputHeight)
        assertEquals(90, camera.rotation)

        val screen = StreamConfig(
            serverUrl = "rtmp://h/l",
            videoSource = VideoSourceType.SCREEN,
            width = 2800,
            height = 1280,
        )
        assertEquals(2800, screen.outputWidth)
        assertEquals(1280, screen.outputHeight)
        assertEquals(0, screen.rotation)
    }

    @Test
    fun `video size label follows the stream orientation`() {
        val size = VideoSize(width = 1920, height = 1080)
        assertEquals("1080×1920", size.label(portrait = true))
        assertEquals("1920×1080", size.label(portrait = false))
    }
}
