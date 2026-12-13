package com.example.rtmp.stream

import android.content.Context
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import androidx.annotation.MainThread
import com.pedro.common.ConnectChecker
import com.pedro.common.StreamingStatsReport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Owns the active RTMP pipeline (video or audio-only) and exposes a single state machine.
 * Every method must be called on the main thread; library callbacks are marshalled back here.
 */
@MainThread
class RtmpEngine(private val context: Context) : ConnectChecker {

    /** Wraps a typed failure so prepare() can distinguish encoder problems from other crashes. */
    private class StreamFailure(val error: StreamError) : Exception()

    private val main = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow<StreamState>(StreamState.Idle)
    val state: StateFlow<StreamState> = _state.asStateFlow()

    private val _stats = MutableStateFlow(LiveStats())
    val stats: StateFlow<LiveStats> = _stats.asStateFlow()

    private val _config = MutableStateFlow(StreamConfig())
    val config: StateFlow<StreamConfig> = _config.asStateFlow()

    private val _hasProjection = MutableStateFlow(false)
    val hasProjection: StateFlow<Boolean> = _hasProjection.asStateFlow()

    private var video: VideoPipeline? = null
    private var audioOnly: AudioOnlyPipeline? = null
    private var projection: MediaProjection? = null
    private var previewSurface: Surface? = null
    private var previewWidth = 0
    private var previewHeight = 0
    private var prepared = false
    private var startedAtElapsed = 0L

    val isStreaming: Boolean
        get() = video?.isStreaming == true || audioOnly?.isStreaming == true

    fun setConfig(config: StreamConfig) {
        _config.value = config
    }

    fun setProjection(mediaProjection: MediaProjection?) {
        projection = mediaProjection
        _hasProjection.value = mediaProjection != null
    }

    /** Builds the pipeline for the current config. Safe to call again after config changes. */
    fun prepare(): Boolean {
        if (isStreaming) stop()
        releasePipelines()
        _state.value = StreamState.Preparing
        val config = _config.value
        return try {
            if (config.videoEnabled) {
                // The screen source needs a projection token, which is only requested when the
                // user actually starts; preview with the camera until then.
                val pipelineConfig = if (config.videoSource == VideoSourceType.SCREEN && projection == null) {
                    config.copy(videoSource = VideoSourceType.CAMERA_BACK)
                } else {
                    config
                }
                val pipeline = VideoPipeline(context, this, pipelineConfig, projection)
                if (!pipeline.prepare()) {
                    pipeline.release()
                    throw StreamFailure(StreamError.VideoEncoderFailed)
                }
                video = pipeline
            } else {
                val pipeline = AudioOnlyPipeline(this, config, projection)
                if (!pipeline.prepare()) {
                    pipeline.release()
                    throw StreamFailure(StreamError.AudioEncoderFailed)
                }
                audioOnly = pipeline
            }
            prepared = true
            previewSurface?.let { surface ->
                if (config.videoEnabled) video?.startPreview(surface, previewWidth, previewHeight)
            }
            _state.value = if (isPreviewing) StreamState.Previewing else StreamState.Idle
            true
        } catch (failure: StreamFailure) {
            prepared = false
            _state.value = StreamState.Error(failure.error)
            false
        } catch (throwable: Throwable) {
            prepared = false
            _state.value = StreamState.Error(StreamError.PrepareFailed)
            false
        }
    }

    fun start(): Boolean {
        val config = _config.value
        val error = config.validationError()
        if (error != null) {
            _state.value = StreamState.Error(StreamError.Config(error))
            return false
        }
        if (config.videoEnabled && config.videoSource == VideoSourceType.SCREEN && projection == null) {
            _state.value = StreamState.Error(StreamError.ScreenNeedsProjection)
            return false
        }
        if (!prepared && !prepare()) return false
        _state.value = StreamState.Connecting
        return try {
            if (config.videoEnabled) video?.start(config.endpoint()) else audioOnly?.start(config.endpoint())
            true
        } catch (throwable: Throwable) {
            stopInternal()
            _state.value = StreamState.Error(StreamError.StartFailed)
            false
        }
    }

    fun stop() {
        stopInternal()
        _stats.value = LiveStats()
        _state.value = if (isPreviewing) StreamState.Previewing else StreamState.Idle
    }

    fun attachPreview(surface: Surface, width: Int, height: Int) {
        previewSurface = surface
        previewWidth = width
        previewHeight = height
        video?.startPreview(surface, width, height)
        if (_state.value == StreamState.Idle) _state.value = StreamState.Previewing
    }

    fun detachPreview() {
        video?.stopPreview()
        previewSurface = null
        if (_state.value == StreamState.Previewing) _state.value = StreamState.Idle
    }

    fun setVideoEnabled(enabled: Boolean) {
        _config.value = _config.value.copy(videoEnabled = enabled)
        reprepare()
    }

    /** Re-creates the pipeline for the current config; restarts the stream when live. */
    fun reprepare() {
        val wasStreaming = isStreaming
        if (wasStreaming) {
            stop()
            if (prepare()) start()
        } else if (prepared) {
            prepare()
        }
    }

    fun switchVideoSource(type: VideoSourceType): Boolean {
        if (type == VideoSourceType.SCREEN && projection == null) {
            _state.value = StreamState.Error(StreamError.ScreenNeedsProjection)
            return false
        }
        _config.value = _config.value.copy(videoSource = type)
        val pipeline = video ?: return false
        return runCatching { pipeline.switchVideoSource(type) }.onFailure {
            _state.value = StreamState.Error(StreamError.SourceSwitch(it.message))
        }.isSuccess
    }

    fun applyAudio(toggles: AudioToggles): Boolean {
        val config = _config.value.copy(audio = toggles)
        _config.value = config
        val result = runCatching {
            video?.applyAudio(toggles)
            audioOnly?.applyAudio(toggles)
        }
        return result.onFailure {
            _state.value = StreamState.Error(StreamError.AudioSwitch(it.message))
        }.isSuccess
    }

    fun setVideoBitrate(bitrate: Int) {
        _config.value = _config.value.copy(videoBitrate = bitrate)
        if (isStreaming) video?.setVideoBitrate(bitrate)
    }

    fun onProjectionStopped() {
        projection = null
        _hasProjection.value = false
        if (isStreaming) {
            stop()
            _state.value = StreamState.Error(StreamError.ProjectionStopped)
        }
    }

    fun release() {
        stopInternal()
        releasePipelines()
        previewSurface = null
        prepared = false
        _stats.value = LiveStats()
        _state.value = StreamState.Idle
    }

    private val isPreviewing: Boolean
        get() = previewSurface != null && video != null

    private fun stopInternal() {
        video?.stop()
        audioOnly?.stop()
    }

    private fun releasePipelines() {
        runCatching { video?.release() }
        runCatching { audioOnly?.release() }
        video = null
        audioOnly = null
        prepared = false
    }

    private fun post(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    override fun onConnectionStarted(url: String) = post {
        _state.value = StreamState.Connecting
    }

    override fun onConnectionSuccess() = post {
        startedAtElapsed = SystemClock.elapsedRealtime()
        _state.value = StreamState.Live(System.currentTimeMillis())
    }

    override fun onConnectionFailed(reason: String) = post {
        val retried = video?.client?.reTry(RETRY_DELAY_MS, reason, null)
            ?: audioOnly?.client?.reTry(RETRY_DELAY_MS, reason, null)
            ?: false
        if (retried) {
            _state.value = StreamState.Reconnecting(reason)
        } else {
            stopInternal()
            _state.value = StreamState.Error(StreamError.Connection(reason))
        }
    }

    override fun onDisconnect() = post {
        _stats.value = LiveStats()
        _state.value = if (isPreviewing) StreamState.Previewing else StreamState.Idle
    }

    override fun onAuthError() = post {
        stopInternal()
        _state.value = StreamState.Error(StreamError.AuthFailed)
    }

    override fun onAuthSuccess() = Unit

    override fun onStreamingStats(report: StreamingStatsReport) = post {
        _stats.value = LiveStats(
            bitrateBps = report.smoothedBitrate,
            durationMs = if (startedAtElapsed == 0L) 0
            else SystemClock.elapsedRealtime() - startedAtElapsed,
            droppedVideoFrames = report.droppedVideoFrames(),
        )
    }

    private fun StreamingStatsReport.droppedVideoFrames(): Long =
        video?.client?.getDroppedVideoFrames() ?: 0L

    private companion object {
        const val RETRY_DELAY_MS = 3000L
    }
}
