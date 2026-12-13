package com.example.rtmp.stream

import android.content.Context
import android.hardware.camera2.CaptureRequest
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import com.example.rtmp.util.AppLog
import android.view.Surface
import com.pedro.common.AudioCodec
import com.pedro.common.ConnectChecker
import com.pedro.common.VideoCodec
import com.pedro.encoder.input.sources.audio.AudioSource
import com.pedro.encoder.input.sources.video.Camera2Source
import com.pedro.encoder.input.sources.video.ScreenSource
import com.pedro.encoder.input.sources.video.VideoSource
import com.pedro.encoder.input.video.CameraHelper
import com.pedro.encoder.input.video.CameraCallbacks
import com.pedro.library.rtmp.RtmpStream
import com.pedro.library.util.streamclient.RtmpStreamClient

/** RTMP push with a video track: camera or screen as the source. */
class VideoPipeline(
    private val context: Context,
    checker: ConnectChecker,
    private val config: StreamConfig,
    private val projection: MediaProjection?,
) {
    private val stream = RtmpStream(
        context,
        checker,
        videoSourceFor(config.videoSource),
        AudioRouter.sourceFor(config.audio, projection),
    ).apply {
        setVideoCodec(VideoCodec.H264)
        setAudioCodec(AudioCodec.AAC)
        getStreamClient().setReTries(config.retries)
        if (config.audio.anyEnabled) getStreamClient().setOnlyVideo(false)
        else getStreamClient().setOnlyVideo(true)
    }

    val client: RtmpStreamClient get() = stream.getStreamClient()

    private val handler = Handler(Looper.getMainLooper())
    private var released = false
    private var audioToggles: AudioToggles = config.audio
    val isStreaming: Boolean get() = stream.isStreaming
    val audioSource: AudioSource get() = stream.audioSource

    fun prepare(): Boolean {
        val videoOk = runCatching {
            stream.prepareVideo(
                config.width,
                config.height,
                config.videoBitrate,
                config.fps,
                2,
                config.rotation,
            )
        }.getOrDefault(false)
        if (!videoOk) return false

        val audioOk = runCatching {
            stream.prepareAudio(
                config.sampleRate,
                config.stereo,
                config.audioBitrate,
                true,
                true,
            )
        }.getOrDefault(false)
        if (!audioOk && config.audio.anyEnabled) return false

        AudioRouter.applyVolumes(stream.audioSource, config.audio)
        return true
    }

    fun startPreview(surface: Surface, width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        runCatching {
            if (stream.isOnPreview) {
                stream.getGlInterface().setPreviewResolution(width, height)
            } else {
                stream.startPreview(surface, width, height)
            }
        }.onFailure { AppLog.e(TAG, "startPreview failed (${width}x$height)", it) }
    }

    fun stopPreview() {
        runCatching { stream.stopPreview() }
    }

    private companion object {
        const val TAG = "VideoPipeline"
        const val ANTI_BANDING_RETRIES = 20
        const val ANTI_BANDING_RETRY_MS = 150L
    }

    fun start(url: String) = stream.startStream(url)

    fun stop() = stream.stopStream()

    fun release() {
        released = true
        handler.removeCallbacksAndMessages(null)
        stream.release()
    }

    fun setVideoBitrate(bitrate: Int) = stream.setVideoBitrateOnFly(bitrate)

    fun switchVideoSource(type: VideoSourceType) {
        val current = stream.videoSource
        if (type != VideoSourceType.SCREEN && current is Camera2Source) {
            val wantFront = type == VideoSourceType.CAMERA_FRONT
            val isFront = current.getCameraFacing() == CameraHelper.Facing.FRONT
            if (wantFront != isFront) current.switchCamera()
            return
        }
        stream.changeVideoSource(videoSourceFor(type))
    }

    fun applyAudio(toggles: AudioToggles) {
        val previous = AudioRouter.modeFor(audioToggles)
        val next = AudioRouter.modeFor(toggles)
        audioToggles = toggles
        if (previous == next) {
            AudioRouter.applyVolumes(stream.audioSource, toggles)
            if (next == AudioMode.NONE) stream.getStreamClient().setOnlyVideo(true)
            return
        }
        val source = AudioRouter.sourceFor(toggles, projection)
        stream.changeAudioSource(source)
        AudioRouter.applyVolumes(source, toggles)
        stream.getStreamClient().setOnlyVideo(next == AudioMode.NONE)
    }

    private fun videoSourceFor(type: VideoSourceType): VideoSource = when (type) {
        VideoSourceType.SCREEN -> ScreenSource(
            context,
            requireNotNull(projection) { "ScreenSource requires a MediaProjection token" },
        )
        VideoSourceType.CAMERA_FRONT -> cameraSource(front = true)
        VideoSourceType.CAMERA_BACK -> cameraSource(front = false)
    }

    private fun cameraSource(front: Boolean): Camera2Source = Camera2Source(context).apply {
        if (front) switchCamera()
        val source = this
        setCameraCallback(object : CameraCallbacks {
            override fun onCameraOpened() = applyAntiBanding(source)

            override fun onCameraChanged(facing: CameraHelper.Facing) = Unit

            override fun onCameraError(error: String) = Unit

            override fun onCameraDisconnected() = Unit
        })
    }

    /** The capture session is created asynchronously, so retry until the request can be applied. */
    private fun applyAntiBanding(source: Camera2Source, attempt: Int = 0) {
        if (released) return
        val mode = when (config.antiBanding) {
            AntiBanding.AUTO -> return
            AntiBanding.HZ50 -> CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_50HZ
            AntiBanding.HZ60 -> CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_60HZ
        }
        val applied = runCatching {
            source.setCustomRequest { builder ->
                builder.set(CaptureRequest.CONTROL_AE_ANTIBANDING_MODE, mode)
            }
        }.getOrDefault(false)
        if (applied) {
            AppLog.i(TAG, "anti-banding mode=$mode applied (attempt=$attempt)")
        } else if (attempt < ANTI_BANDING_RETRIES) {
            handler.postDelayed({ applyAntiBanding(source, attempt + 1) }, ANTI_BANDING_RETRY_MS)
        } else {
            AppLog.w(TAG, "anti-banding mode=$mode was NOT applied")
        }
    }

}
