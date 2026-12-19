package com.example.rtmp

import android.content.Context
import android.view.Surface
import com.example.rtmp.data.ConfigStore
import com.example.rtmp.data.EndpointHistory
import com.example.rtmp.data.EndpointHistoryStore
import com.example.rtmp.data.SavedEndpoint
import com.example.rtmp.stream.AudioToggles
import com.example.rtmp.stream.AntiBanding
import com.example.rtmp.stream.DeviceCapabilities
import com.example.rtmp.stream.LiveStats
import com.example.rtmp.stream.RtmpEngine
import com.example.rtmp.stream.StreamConfig
import com.example.rtmp.stream.StreamOptions
import com.example.rtmp.stream.StreamState
import com.example.rtmp.stream.VideoSourceType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.cancel

/**
 * UI-facing facade: holds the configuration, the probed device capabilities and the bound engine.
 * All engine calls are forwarded on the main thread.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StreamController(private val context: Context) {

    private val store = ConfigStore(context)
    private val endpointStore = EndpointHistoryStore(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _config = MutableStateFlow(store.load())
    val config: StateFlow<StreamConfig> = _config.asStateFlow()

    private val _endpointHistory = MutableStateFlow(endpointStore.load())
    val endpointHistory: StateFlow<List<SavedEndpoint>> = _endpointHistory.asStateFlow()

    private val _capabilities = MutableStateFlow<DeviceCapabilities?>(null)
    val capabilities: StateFlow<DeviceCapabilities?> = _capabilities.asStateFlow()

    private val _capabilitiesFailed = MutableStateFlow(false)
    val capabilitiesFailed: StateFlow<Boolean> = _capabilitiesFailed.asStateFlow()

    private val _engine = MutableStateFlow<RtmpEngine?>(null)
    private var pendingSurface: Surface? = null
    private var pendingWidth = 0
    private var pendingHeight = 0
    private val idleStates = flowOf(StreamState.Idle)

    val state: StateFlow<StreamState> = _engine
        .flatMapLatest { it?.state ?: idleStates }
        .stateIn(scope, SharingStarted.Eagerly, StreamState.Idle)

    val stats: StateFlow<LiveStats> = _engine
        .flatMapLatest { it?.stats ?: flowOf(LiveStats()) }
        .stateIn(scope, SharingStarted.Eagerly, LiveStats())

    val projectionAvailable: StateFlow<Boolean> = _engine
        .flatMapLatest { it?.hasProjection ?: flowOf(false) }
        .stateIn(scope, SharingStarted.Eagerly, false)

    init {
        scope.launch {
            val caps = withContext(Dispatchers.Default) {
                runCatching { DeviceCapabilities.load(context) }.getOrNull()
            }
            if (caps == null) {
                _capabilitiesFailed.value = true
            } else {
                _capabilities.value = caps
                normalizeForSource(_config.value.videoSource)
            }
        }
    }

    /** Drops a stored size/fps the given source cannot produce and refreshes the bitrate. */
    private fun normalizeForSource(source: VideoSourceType) {
        val caps = capabilities.value ?: return
        val supported = caps.resolutions(source)
        if (supported.isEmpty()) return
        val config = _config.value
        if (supported.any { it.width == config.width && it.height == config.height }) return
        val fallback = StreamOptions.defaultResolution(caps, source)
        updateConfig {
            it.copy(
                width = fallback.width,
                height = fallback.height,
                fps = it.fps.coerceAtMost(fallback.maxFps),
            )
        }
        applyRecommendedBitrate()
    }

    fun attach(engine: RtmpEngine) {
        engine.setConfig(_config.value)
        _engine.value = engine
        pendingSurface?.let { engine.attachPreview(it, pendingWidth, pendingHeight) }
    }

    fun detach() {
        _engine.value = null
    }

    fun updateConfig(transform: (StreamConfig) -> StreamConfig) {
        val updated = transform(_config.value)
        if (updated == _config.value) return
        _config.value = updated
        store.save(updated)
        _engine.value?.setConfig(updated)
    }

    fun attachPreview(surface: Surface, width: Int, height: Int) {
        pendingSurface = surface
        pendingWidth = width
        pendingHeight = height
        _engine.value?.attachPreview(surface, width, height)
    }

    fun detachPreview() {
        pendingSurface = null
        _engine.value?.detachPreview()
    }

    fun start(): Boolean {
        val started = _engine.value?.start() ?: false
        if (started) {
            val current = _config.value
            rememberEndpoint(SavedEndpoint(current.serverUrl, current.streamKey))
        }
        return started
    }

    /** Fills both server fields from a remembered entry and promotes it to the front. */
    fun applyEndpoint(endpoint: SavedEndpoint) {
        updateConfig { it.copy(serverUrl = endpoint.serverUrl, streamKey = endpoint.streamKey) }
        rememberEndpoint(endpoint)
    }

    /** Writes just the scheme, so the user can type host and path after it. */
    fun applyScheme() {
        updateConfig { it.copy(serverUrl = StreamConfig.SCHEME) }
    }

    fun removeEndpoint(serverUrl: String) {
        val updated = EndpointHistory.remove(_endpointHistory.value, serverUrl)
        if (updated == _endpointHistory.value) return
        _endpointHistory.value = updated
        endpointStore.save(updated)
    }

    private fun rememberEndpoint(endpoint: SavedEndpoint) {
        val updated = EndpointHistory.record(_endpointHistory.value, endpoint)
        if (updated == _endpointHistory.value) return
        _endpointHistory.value = updated
        endpointStore.save(updated)
    }

    fun stop() {
        _engine.value?.stop()
    }

    fun setVideoEnabled(enabled: Boolean) {
        if (_config.value.videoEnabled == enabled) return
        // The screen source cannot start without a projection token; fall back to the camera so a
        // stream never runs a source the UI does not show.
        val source = if (enabled && _config.value.videoSource == VideoSourceType.SCREEN &&
            !projectionAvailable.value
        ) {
            VideoSourceType.CAMERA_BACK
        } else {
            _config.value.videoSource
        }
        updateConfig { it.copy(videoEnabled = enabled, videoSource = source) }
        if (enabled) normalizeForSource(source)
        _engine.value?.setVideoEnabled(enabled)
    }

    fun setVideoSource(source: VideoSourceType) {
        if (_config.value.videoSource == source) return
        val engine = _engine.value
        if (engine?.isStreaming == true) return // sources are locked while live
        updateConfig { it.copy(videoSource = source) }
        normalizeForSource(source)
        if (engine != null) {
            // Without a projection token the screen source cannot start yet; keep previewing
            // with the camera and let startStream() request the token.
            if (source == VideoSourceType.SCREEN && !projectionAvailable.value) {
                engine.reprepare()
            } else {
                engine.switchVideoSource(source)
            }
        }
    }

    fun setAudioToggles(toggles: AudioToggles) {
        if (_config.value.audio == toggles) return
        updateConfig { it.copy(audio = toggles) }
        _engine.value?.applyAudio(toggles)
    }

    fun setVideoBitrate(bitrate: Int) {
        updateConfig { it.copy(videoBitrate = bitrate) }
        val engine = _engine.value ?: return
        // While live the encoder can change bitrate on the fly; otherwise it is applied on prepare().
        if (engine.isStreaming) engine.setVideoBitrate(bitrate)
    }

    fun setAntiBanding(mode: AntiBanding) {
        updateConfig { it.copy(antiBanding = mode) }
        reprepareIfIdle()
    }

    fun setResolution(width: Int, height: Int, maxFps: Int) {
        updateConfig { config ->
            val fps = config.fps.coerceAtMost(maxFps)
            config.copy(width = width, height = height, fps = fps)
        }
        applyRecommendedBitrate()
        reprepareIfIdle()
    }

    fun setFps(fps: Int) {
        updateConfig { it.copy(fps = fps) }
        applyRecommendedBitrate()
        reprepareIfIdle()
    }

    /** Applies the recommended bitrate for the current size/fps whenever those change. */
    private fun applyRecommendedBitrate() {
        val caps = capabilities.value ?: return
        val config = _config.value
        val target = StreamConfig.recommendedBitrate(config.width, config.height, config.fps)
            .coerceAtMost(caps.encoder.bitrateRange.last)
        if (target == config.videoBitrate) return
        updateConfig { it.copy(videoBitrate = target) }
        _engine.value?.setVideoBitrate(target)
    }

    fun setAudioFormat(sampleRate: Int, stereo: Boolean, bitrate: Int) {
        updateConfig { it.copy(sampleRate = sampleRate, stereo = stereo, audioBitrate = bitrate) }
        reprepareIfIdle()
    }

    /** Re-creates encoders after a change that requires it, only when nothing is live. */
    fun reprepareIfIdle() {
        val engine = _engine.value ?: return
        if (engine.isStreaming) return
        if (engine.state.value is StreamState.Live || engine.state.value is StreamState.Connecting) return
        engine.prepare()
    }

    /** Cancels background work; call from the owner's onDestroy. */
    fun release() {
        _engine.value = null
        scope.cancel()
    }
}
