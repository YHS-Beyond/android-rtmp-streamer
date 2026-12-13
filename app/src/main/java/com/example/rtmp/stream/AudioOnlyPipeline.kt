package com.example.rtmp.stream

import android.media.MediaCodec
import android.media.MediaFormat
import android.media.projection.MediaProjection
import com.pedro.common.AudioCodec
import com.pedro.common.ConnectChecker
import com.pedro.common.TimeUtils
import com.pedro.encoder.audio.AudioEncoder
import com.pedro.encoder.audio.GetAudioData
import com.pedro.encoder.input.sources.audio.AudioSource
import com.pedro.library.util.streamclient.RtmpStreamClient
import com.pedro.rtmp.rtmp.RtmpClient
import java.nio.ByteBuffer

/** RTMP push with audio only - no camera, no GL, no video encoder (screen-off friendly). */
class AudioOnlyPipeline(
    checker: ConnectChecker,
    private val config: StreamConfig,
    private val projection: MediaProjection?,
) {
    private val rtmp = RtmpClient(checker)
    val client = RtmpStreamClient(rtmp, null)
    private val encoder = AudioEncoder(object : GetAudioData {
        override fun getAudioData(audioBuffer: ByteBuffer, info: MediaCodec.BufferInfo) {
            rtmp.sendAudio(audioBuffer, info)
        }

        override fun onAudioFormat(mediaFormat: MediaFormat) = Unit
    })

    private var source: AudioSource? = null
    private var audioToggles: AudioToggles = config.audio

    var isStreaming = false
        private set

    init {
        rtmp.setAudioCodec(AudioCodec.AAC)
        client.setOnlyAudio(true)
        client.setReTries(config.retries)
    }

    val audioSource: AudioSource? get() = source

    fun prepare(): Boolean {
        val src = AudioRouter.sourceFor(config.audio, projection)
        source = src
        if (!runCatching { src.init(config.sampleRate, config.stereo, true, true) }.getOrDefault(false)) {
            return false
        }
        rtmp.setAudioInfo(config.sampleRate, config.stereo)
        AudioRouter.applyVolumes(src, config.audio)
        return runCatching {
            encoder.prepareAudioEncoder(config.audioBitrate, config.sampleRate, config.stereo)
        }.getOrDefault(false)
    }

    fun start(url: String) {
        val src = source ?: return
        encoder.start(TimeUtils.getCurrentTimeMicro())
        src.start(encoder)
        rtmp.connect(url)
        isStreaming = true
    }

    fun stop() {
        if (!isStreaming) return
        rtmp.disconnect()
        source?.stop()
        encoder.stop()
        isStreaming = false
    }

    fun release() {
        stop()
        source?.release()
        source = null
    }

    fun applyAudio(toggles: AudioToggles) {
        val current = source
        val previous = AudioRouter.modeFor(audioToggles)
        val next = AudioRouter.modeFor(toggles)
        audioToggles = toggles
        if (current != null && previous == next) {
            AudioRouter.applyVolumes(current, toggles)
            return
        }
        runCatching { current?.stop() }
        runCatching { current?.release() }
        source = null
        val replacement = AudioRouter.sourceFor(toggles, projection)
        if (!runCatching { replacement.init(config.sampleRate, config.stereo, true, true) }.getOrDefault(false)) {
            runCatching { replacement.release() }
            return
        }
        AudioRouter.applyVolumes(replacement, toggles)
        source = replacement
        if (isStreaming) replacement.start(encoder)
    }
}
