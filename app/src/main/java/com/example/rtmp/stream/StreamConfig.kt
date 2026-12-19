package com.example.rtmp.stream

/** Reasons a configuration cannot be streamed; mapped to UI strings by the caller. */
enum class ConfigError { MISSING_SERVER, BAD_SCHEME, WHITESPACE, NOTHING_ENABLED }

data class StreamConfig(
    val serverUrl: String = "",
    val streamKey: String = "",
    val videoEnabled: Boolean = true,
    val videoSource: VideoSourceType = VideoSourceType.CAMERA_BACK,
    val width: Int = 1920,
    val height: Int = 1080,
    val fps: Int = 30,
    val videoBitrate: Int = 2_500_000,
    val antiBanding: AntiBanding = AntiBanding.AUTO,
    val audio: AudioToggles = AudioToggles(),
    val sampleRate: Int = 48_000,
    val stereo: Boolean = true,
    val audioBitrate: Int = 128_000,
    val retries: Int = 10,
) {
    val isScreen: Boolean get() = videoSource == VideoSourceType.SCREEN

    /** Cameras stream portrait (frames rotated 90°); screen capture fills the chosen canvas. */
    val rotation: Int get() = if (isScreen) 0 else 90

    val outputWidth: Int get() = if (isScreen) width else height
    val outputHeight: Int get() = if (isScreen) height else width

    fun endpoint(): String = buildEndpoint(serverUrl, streamKey)

    fun validationError(): ConfigError? = when {
        serverUrl.isBlank() -> ConfigError.MISSING_SERVER
        !serverUrl.startsWith(SCHEME) -> ConfigError.BAD_SCHEME
        serverUrl.any { it.isWhitespace() } -> ConfigError.WHITESPACE
        addressWithoutScheme().isBlank() -> ConfigError.MISSING_SERVER
        !videoEnabled && !audio.anyEnabled -> ConfigError.NOTHING_ENABLED
        else -> null
    }

    /** The URL minus its scheme and trailing slashes; blank when only the scheme is filled in. */
    private fun addressWithoutScheme(): String = serverUrl.trim()
        .removePrefix(SCHEME)
        .trim('/')

    companion object {
        /** The only scheme this app supports. */
        const val SCHEME = "rtmp://"

        fun buildEndpoint(server: String, key: String): String {
            val base = server.trim().trimEnd('/')
            val stream = key.trim().trimStart('/')
            return if (stream.isEmpty()) base else "$base/$stream"
        }

        /**
         * Recommended H.264 bitrate: 0.1 bit per pixel per frame, rounded up to the next kbps
         * so no fraction of the calculated bandwidth is lost.
         */
        fun recommendedBitrate(width: Int, height: Int, fps: Int): Int {
            val kbps = (width.toLong() * height * fps + 9_999) / 10_000
            return kbps.coerceAtLeast(300).toInt() * 1000
        }
    }
}
