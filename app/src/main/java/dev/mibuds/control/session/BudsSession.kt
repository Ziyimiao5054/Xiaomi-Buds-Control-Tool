package dev.mibuds.control.session

import dev.mibuds.control.util.AppLog
import dev.mibuds.control.data.AncLevels
import dev.mibuds.control.data.AncMode
import dev.mibuds.control.data.AudioMode
import dev.mibuds.control.data.BudsUiState
import dev.mibuds.control.data.ConnectionPhase
import dev.mibuds.control.data.Ear
import dev.mibuds.control.data.Eq
import dev.mibuds.control.data.GestureAction
import dev.mibuds.control.data.GestureBinding
import dev.mibuds.control.data.GestureType
import dev.mibuds.control.data.LongPressMask
import dev.mibuds.control.data.Scene
import dev.mibuds.control.data.SoundMode
import dev.mibuds.control.data.SoundPreset
import dev.mibuds.control.data.TransparencyLevel
import dev.mibuds.control.protocol.Buds8ProCodec
import dev.mibuds.control.protocol.BudsMessage
import dev.mibuds.control.protocol.ConfigIds
import dev.mibuds.control.protocol.MessageType
import dev.mibuds.control.protocol.Opcode
import dev.mibuds.control.protocol.ProtocolEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Independent protocol driver, derived from captures + RE report.
 *
 * Design rules taken from the RE report (all observed on hardware):
 * - every earbud push (`0xF4`, `0x0E`, `0x07`) is acknowledged, or it is re-sent;
 * - mode and level follow device events; non-pushing switches use optimistic state + read-back;
 * - `0x0B` level bytes are ignored unless the mode they arrive with is ANC or transparency;
 * - smart ANC locks the manual depth, and an active scene forces ANC off — both are refused
 *   locally instead of sending a command the firmware will override.
 */
class BudsSession(
    private val codec: Buds8ProCodec = Buds8ProCodec(),
    private val scope: CoroutineScope? = null,
) {
    private val _state = MutableStateFlow(BudsUiState())
    val state: StateFlow<BudsUiState> = _state.asStateFlow()

    private var sink: ((ByteArray) -> Unit)? = null
    /** UI 线程与读线程都会发帧，序号必须是原子的。 */
    private val sequence = java.util.concurrent.atomic.AtomicInteger(0)
    private var initialized = false
    private var pendingAudioMode: AudioMode? = null
    private var pendingHeadTracking: Boolean? = null
    private var pendingPreset: SoundPreset? = null
    private var presetAttempts = 0
    private var pendingGains: List<Int>? = null
    private var pendingTransparency: TransparencyLevel? = null
    private var pendingAncMode: AncMode? = null
    private var ancModeJob: Job? = null
    private var transparencyJob: Job? = null
    private var audioAttempts = 0
    private var findBudsJob: Job? = null
    private var sweepJob: Job? = null

    fun attach(sink: (ByteArray) -> Unit) {
        this.sink = sink
    }

    fun detach() {
        sink = null
    }

    fun onConnected(name: String?, address: String?) {
        sequence.set(0)
        initialized = false
        // A reconnect must not wipe what the UI already knows: the values stay until fresh
        // read-backs arrive, so a short channel drop does not make the screen jump around.
        _state.update { current ->
            val switchedDevice = address != null && address != current.address
            current.copy(
                connection = ConnectionPhase.Handshaking,
                // A different earbud gets its own name; reconnecting the same one keeps the last
                // known label when the stack cannot provide it right now.
                deviceName = if (switchedDevice) name ?: address else name ?: current.deviceName,
                address = address ?: current.address,
                lastError = null,
            )
        }
        val (frame, _) = codec.startAuthentication(nextSequence())
        send(frame)
    }

    fun onDisconnected(reason: String?) {
        initialized = false
        cancelPendingWork()
        _state.update {
            it.copy(
                connection = if (reason == null) ConnectionPhase.Idle else ConnectionPhase.Failed,
                lastError = reason?.let(::friendlyReason),
                // 电量与佩戴随时间失效，断开后继续显示会误导（尤其换了另一副耳机时）。
                batteries = emptyMap(),
                wear = null,
                findingBuds = false,
                ancStateKnown = false,
            )
        }
    }

    /** 断开时把在途请求与定时任务一并取消，避免旧状态覆盖新会话。 */
    private fun cancelPendingWork() {
        pendingAudioMode = null
        pendingPreset = null
        pendingGains = null
        pendingTransparency = null
        pendingAncMode = null
        ancModeJob?.cancel()
        ancModeJob = null
        transparencyJob?.cancel()
        transparencyJob = null
        findBudsJob?.cancel()
        findBudsJob = null
        sweepJob?.cancel()
        sweepJob = null
    }

    /** Keeps decoder jargon out of the interface; the raw text still goes to logcat. */
    private fun friendlyReason(reason: String): String = when {
        reason.contains("unknown message", ignoreCase = true) -> "耳机返回了无法识别的数据"
        reason.contains("0x", ignoreCase = true) -> "耳机返回了无法识别的数据"
        else -> reason
    }

    fun onFailure(message: String) {
        _state.update { it.copy(connection = ConnectionPhase.Failed, lastError = message) }
    }

    fun handle(message: BudsMessage) {
        when (message.opcode) {
            Opcode.AUTH_CHALLENGE -> handleAuthChallenge(message)
            Opcode.AUTH_CONFIRM -> handleAuthConfirm(message)

            Opcode.GET_DEVICE_INFO -> {
                val info = codec.parseDeviceInfo(message.payload)
                apply(info)
                _state.update { it.copy(connection = ConnectionPhase.Ready) }
            }

            Opcode.GET_DEVICE_RUN_INFO -> apply(codec.parseRunInfo(message.payload))

            Opcode.GET_CONFIG -> codec.parseConfigPayload(message.payload).forEach(::apply)

            Opcode.NOTIFY_CONFIG -> {
                codec.parseConfigPayload(message.payload).forEach(::apply)
                send(codec.ack(Opcode.NOTIFY_CONFIG, message.sequence))
            }

            Opcode.REPORT_STATUS -> {
                codec.parseStatusReport(message.payload).forEach(::apply)
                send(codec.ack(Opcode.REPORT_STATUS, message.sequence))
            }

            // Buds 8 Pro pushes this one-byte event; the 5 Pro has no such opcode but the
            // acknowledgement is harmless and required here.
            Opcode.EARBUDS_EVENT_07 -> send(codec.ack(Opcode.EARBUDS_EVENT_07, message.sequence))

            // The earbuds re-send the ambient mode through 0x08 when a scene forces ANC off.
            Opcode.ANC -> if (message.type != MessageType.RESPONSE) {
                codec.parseStatusReport(message.payload).forEach(::apply)
                send(codec.ack(Opcode.ANC, message.sequence))
            }

            // Phone-to-earbud only; a reply here would be a firmware bug.
            Opcode.SET_CONFIG -> Unit

            null -> {
                // 原文只进日志：界面上不出现十六进制。
                AppLog.d(
                    "BudsSession",
                    "unknown opcode 0x%02X payload %s".format(
                        message.opcodeCode.toInt() and 0xFF,
                        message.payload.joinToString("") { b -> "%02x".format(b.toInt() and 0xFF) },
                    ),
                )
                _state.update { it.copy(lastEvent = "收到未知指令，已忽略") }
            }
        }
    }

    private fun handleAuthChallenge(message: BudsMessage) {
        if (message.type == MessageType.RESPONSE) {
            send(codec.authConfirmed(nextSequence()))
        } else {
            val payload = message.payload
            if (payload.size < 17) return
            send(codec.challengeResponse(message.sequence, payload.copyOfRange(1, 17)))
        }
    }

    private fun handleAuthConfirm(message: BudsMessage) {
        if (message.type == MessageType.RESPONSE) return
        send(codec.authConfirmAck(message.sequence))
        if (initialized) return
        initialized = true
        // The stock app stamps the device clock right after the handshake; the value is Unix
        // seconds, so sending the phone's clock keeps the earbuds' time in sync.
        send(codec.setDeviceTime(nextSequence(), System.currentTimeMillis() / 1000))
        send(codec.getDeviceInfo(nextSequence()))
        send(codec.getRunInfo(nextSequence()))
        send(codec.getConfigs(nextSequence(), BudsUiState.CONFIG_IDS))
    }

    // ---- event application -----------------------------------------------------------


    /**
     * 音效预设的读回处理。
     *
     * 重试会发帧，属于副作用；之前它写在 `_state.update {}` 里，而 `update` 在并发下会重跑
     * lambda，于是重试被发送两次。现在决策与副作用都在 update 之外完成。
     */
    private fun applySoundPreset(actual: SoundPreset?) {
        if (actual == null) return
        val pending = pendingPreset
        when {
            pending == null -> _state.update { it.copy(soundPreset = actual) }

            actual == pending -> {
                pendingPreset = null
                _state.update { it.copy(soundPreset = actual) }
            }

            presetAttempts < PRESET_ATTEMPTS -> {
                presetAttempts++
                send(codec.setSoundPreset(nextSequence(), pending))
                send(codec.getConfigs(nextSequence(), listOf(ConfigIds.SOUND_PRESET)))
            }

            else -> {
                pendingPreset = null
                _state.update {
                    it.copy(
                        soundPreset = actual,
                        lastError = "音效预设切换未生效：耳机仍为「${actual.label}」",
                    )
                }
            }
        }
    }

    /** 空间音频的读回处理，副作用同样放在 update 之外。 */
    private fun applyAudioMode(value: Int) {
        val actual = AudioMode.fromWire(value)
        val target = pendingAudioMode
        when {
            target == null -> _state.update { it.copy(audioMode = actual) }

            actual == target -> {
                pendingAudioMode = null
                _state.update { it.copy(audioMode = actual) }
            }

            audioAttempts < AUDIO_MODE_ATTEMPTS -> {
                // 读回可能抢在写入前面，再问一次
                audioAttempts++
                sendAudioModeWrite(target)
            }

            else -> {
                pendingAudioMode = null
                _state.update {
                    it.copy(
                        audioMode = actual,
                        lastError = "空间音频切换未生效：耳机仍为「${actual?.label ?: "未知"}」",
                    )
                }
            }
        }
    }

    private fun apply(event: ProtocolEvent) {
        when (event) {
            is ProtocolEvent.DeviceInfo -> _state.update {
                it.copy(productString = event.productString, deviceRecords = event.records)
            }

            is ProtocolEvent.RunInfo -> _state.update {
                it.copy(
                    macLeft = event.macLeft,
                    macRight = event.macRight,
                    runInfoRecords = event.records,
                )
            }

            is ProtocolEvent.Batteries -> _state.update {
                it.copy(batteries = it.batteries + event.batteries)
            }

            is ProtocolEvent.AmbientMode -> _state.update { current ->
                val pending = pendingAncMode
                // 写入尚未生效前，耳机可能先回推旧模式；此时保留用户的选择，避免状态反转。
                if (pending != null && event.mode != pending) return@update current
                if (pending != null) {
                    pendingAncMode = null
                    ancModeJob?.cancel()
                    ancModeJob = null
                }
                val forcedByScene = event.mode == AncMode.OFF &&
                    current.scene != null && current.scene != Scene.OFF &&
                    current.ancMode != AncMode.OFF
                current.copy(
                    ancMode = event.mode,
                    ancStateKnown = true,
                    lastEvent = if (forcedByScene) "场景生效：耳机已强制关闭降噪" else current.lastEvent,
                )
            }

            is ProtocolEvent.AmbientLevel -> _state.update { current ->
                val pending = pendingAncMode
                if (pending != null && event.mode != pending) return@update current
                if (pending != null) {
                    pendingAncMode = null
                    ancModeJob?.cancel()
                    ancModeJob = null
                }
                when (event.mode) {
                    // Level only means something for the mode it arrived with (report §11.3).
                    AncMode.NOISE_CANCELLING -> current.copy(
                        ancLevel = AncLevels.coerce(event.level),
                        ancLevelKnown = true,
                    )

                    AncMode.TRANSPARENCY -> {
                        transparencyJob?.cancel()
                        transparencyJob = null
                        val requested = pendingTransparency
                        pendingTransparency = null
                        val confirmed = TransparencyLevel.fromWire(event.level)
                        current.copy(
                            transparencyLevel = confirmed ?: current.transparencyLevel,
                            lastError = if (requested != null && confirmed != null && confirmed != requested) {
                                "通透档位未生效，已恢复上次设置"
                            } else {
                                current.lastError
                            },
                        )
                    }

                    AncMode.OFF -> current
                }
            }

            is ProtocolEvent.Wear -> _state.update { it.copy(wear = event.state) }

            is ProtocolEvent.SmartAnc -> _state.update { current ->
                current.copy(
                    smartAnc = event.enabled,
                    lastEvent = if (event.enabled) "智能降噪已开启：手动档位锁定" else current.lastEvent,
                )
            }

            is ProtocolEvent.SceneChanged -> _state.update { current ->
                val entering = event.scene != null && event.scene != Scene.OFF
                current.copy(
                    scene = event.scene,
                    lastEvent = when {
                        entering -> "场景已开启：降噪由耳机接管"
                        current.scene != null && current.scene != Scene.OFF -> "场景已关闭：耳机恢复原模式"
                        else -> current.lastEvent
                    },
                )
            }

            is ProtocolEvent.AdaptiveSound -> _state.update { it.copy(adaptiveSound = event.enabled) }

            is ProtocolEvent.SoundModeChanged -> _state.update { it.copy(soundMode = event.mode) }

            is ProtocolEvent.SoundPresetChanged -> applySoundPreset(event.preset)

            is ProtocolEvent.EqCurveChanged -> _state.update { current ->
                pendingGains?.let { pendingGains = null }
                current.copy(eqGains = event.gains, eqCurveHex = null)
            }

            is ProtocolEvent.GesturesChanged -> _state.update { current ->
                current.copy(
                    gestures = event.bindings.associateBy { it.type },
                    gestureConfigHex = null,
                )
            }

            is ProtocolEvent.MultipointChanged -> _state.update { current ->
                current.copy(multipoint = event.enabled)
            }

            is ProtocolEvent.FirmwareVersion -> _state.update { current ->
                current.copy(firmwareVersion = event.version)
            }

            is ProtocolEvent.LongPressMaskChanged -> _state.update { current ->
                current.copy(longPressMask = event.left to event.right, longGestureConfigHex = null)
            }

            is ProtocolEvent.AudioModeChanged -> applyAudioMode(event.value)

            is ProtocolEvent.HeadTrackingChanged -> applyHeadTracking(event.enabled)

            is ProtocolEvent.RawConfig -> _state.update { current ->
                val id = event.id
                when (id) {
                    ConfigIds.GESTURES ->
                        current.copy(gestureConfigHex = event.hex)

                    ConfigIds.LONG_GESTURES ->
                        current.copy(longGestureConfigHex = event.hex)

                    ConfigIds.EQ_CURVE ->
                        current.copy(eqCurveHex = event.hex)

                    else -> current.copy(extraConfigs = current.extraConfigs + (id to event.hex))
                }
            }

            is ProtocolEvent.RawRecord -> _state.update {
                it.copy(extraConfigs = it.extraConfigs + (-event.cat to event.hex))
            }
        }
    }

    // ---- user commands ---------------------------------------------------------------

    /**
     * Mode switch: the tile and the ambient card move on the tap itself, the write goes out, and
     * the device's `0x0B` report confirms it. A report carrying the *previous* mode is ignored while
     * the request is pending; if nothing confirms within [ANC_CONFIRM_TIMEOUT_MS] the interface
     * falls back to the value it had before the tap.
     */
    fun setAncMode(mode: AncMode) {
        val current = _state.value
        if (current.scene != null && current.scene != Scene.OFF) {
            _state.update { it.copy(lastError = "场景开启时模式由耳机接管，请先关闭场景") }
            return
        }
        if (pendingAncMode == mode) return
        if (pendingAncMode == null && current.ancMode == mode) return

        val previous = current.ancMode
        pendingAncMode = mode
        _state.update { it.copy(ancMode = mode) }
        send(codec.setAncMode(nextSequence(), mode))
        send(codec.getConfigs(nextSequence(), listOf(ConfigIds.AMBIENT_LEVEL)))

        ancModeJob?.cancel()
        ancModeJob = scope?.launch {
            delay(ANC_CONFIRM_TIMEOUT_MS)
            if (pendingAncMode == mode) {
                pendingAncMode = null
                _state.update {
                    it.copy(ancMode = previous, lastError = "模式未生效，已恢复上次设置")
                }
            }
        }
    }

    fun setAncLevel(level: Int) {
        val current = _state.value
        if (current.smartAnc) {
            _state.update { it.copy(lastError = "智能降噪开启，手动档位已锁定") }
            return
        }
        if (current.ancMode != AncMode.NOISE_CANCELLING) {
            _state.update { it.copy(lastError = "只有降噪模式下才能调整档位") }
            return
        }
        send(codec.setAncLevel(nextSequence(), level))
    }

    /**
     * Transparency preset. The pill moves immediately, the write goes out, and the device's own
     * `0x0B` report confirms it; if nothing confirms within [TRANSPARENCY_CONFIRM_TIMEOUT_MS] the
     * UI falls back to the value it had before the tap. Rapid repeat taps on the same target are
     * ignored while one request is in flight.
     */
    fun setTransparencyLevel(level: TransparencyLevel) {
        val current = _state.value
        if (pendingTransparency == level) return
        if (pendingTransparency == null && current.transparencyLevel == level) return

        val previous = current.transparencyLevel
        pendingTransparency = level
        _state.update { it.copy(transparencyLevel = level) }
        send(codec.setTransparencyLevel(nextSequence(), level))

        transparencyJob?.cancel()
        transparencyJob = scope?.launch {
            delay(TRANSPARENCY_CONFIRM_TIMEOUT_MS)
            if (pendingTransparency == level) {
                pendingTransparency = null
                _state.update {
                    it.copy(
                        transparencyLevel = previous,
                        lastError = "通透档位未生效，已恢复上次设置",
                    )
                }
            }
        }
    }

    /**
     * Switches that the firmware does **not** echo back (0x29 / 0x66 / 0x67 have no push path on
     * this model) need two things: an immediate optimistic update so the tap is not dead, and a
     * read-back so the device stays the source of truth. ANC mode/level are excluded, they push.
     */
    fun setSmartAnc(enabled: Boolean) {
        _state.update { it.copy(smartAnc = enabled) }
        send(codec.setSmartAnc(nextSequence(), enabled))
        send(codec.getConfigs(nextSequence(), listOf(ConfigIds.SMART_ANC)))
    }

    fun setScene(scene: Scene) {
        _state.update { it.copy(scene = scene) }
        send(codec.setScene(nextSequence(), scene))
        send(codec.getConfigs(nextSequence(), listOf(ConfigIds.SCENE)))
    }

    /** 双设备连接：写一字节，耳机不推送，写完立刻读回确认。 */
    fun setMultipoint(enabled: Boolean) {
        _state.update { it.copy(multipoint = enabled) }
        send(codec.writeConfig(nextSequence(), ConfigIds.MULTIPOINT, if (enabled) 1 else 0))
        send(codec.getConfigs(nextSequence(), listOf(ConfigIds.MULTIPOINT)))
        _state.update { it.copy(lastEvent = if (enabled) "双设备连接已开启" else "双设备连接已关闭") }
    }

    fun setAdaptiveSound(enabled: Boolean) {
        _state.update { it.copy(adaptiveSound = enabled) }
        send(codec.setAdaptiveSound(nextSequence(), enabled))
        send(codec.getConfigs(nextSequence(), listOf(ConfigIds.ADAPTIVE_SOUND)))
    }

    fun setSoundMode(mode: SoundMode) = send(codec.setSoundMode(nextSequence(), mode))

    /**
     * Sound preset (`0x07`). The stock app reads it back right after writing, because the firmware
     * silently ignores some transitions; the same retry/verify loop is used here.
     */
    fun setSoundPreset(preset: SoundPreset) {
        pendingPreset = preset
        presetAttempts = 1
        _state.update { it.copy(soundPreset = preset) }
        send(codec.setSoundPreset(nextSequence(), preset))
        send(codec.getConfigs(nextSequence(), listOf(ConfigIds.SOUND_PRESET)))
    }

    /** Writes the whole ten-band curve; the firmware has no single-band write. */
    fun setEqGains(gains: List<Int>) {
        require(gains.size == Eq.BANDS) { "expected ${Eq.BANDS} bands" }
        val normalised = gains.map(Eq::coerce)
        pendingGains = normalised
        _state.update { it.copy(eqGains = normalised) }
        send(codec.writeEqCurve(nextSequence(), normalised))
        send(codec.getConfigs(nextSequence(), listOf(ConfigIds.EQ_CURVE)))
    }

    /** Updates one band and resends the whole curve, matching how the firmware expects it. */
    fun setEqGain(index: Int, gainDb: Int) {
        val current = _state.value.eqGains ?: Eq.flat()
        setEqGains(current.toMutableList().also { it[index] = Eq.coerce(gainDb) })
    }

    /** Reset uses its own short command; the curve is read back because the command says nothing. */
    fun resetEq() {
        pendingGains = Eq.flat()
        _state.update { it.copy(eqGains = Eq.flat()) }
        send(codec.resetEq(nextSequence()))
        send(codec.getConfigs(nextSequence(), listOf(ConfigIds.EQ_CURVE)))
    }

    fun refreshConfigs() = send(codec.getConfigs(nextSequence(), BudsUiState.CONFIG_IDS))

    /**
     * Spatial audio: `0x1D` writes the mode and `0x1E` reports the same state back. The earbuds do
     * not push this switch, so the only proof it landed is the read-back — a mismatch is retried
     * and finally surfaced instead of silently snapping the UI back.
     */
    fun setAudioMode(mode: AudioMode) {
        pendingAudioMode = mode
        audioAttempts = 1
        _state.update { it.copy(audioMode = mode) }
        // Leaving Xiaomi spatial audio makes head tracking meaningless, so drop it in the same turn.
        if (mode != AudioMode.XIAOMI && _state.value.headTracking == true) {
            _state.update { it.copy(headTracking = false) }
            send(codec.setHeadTracking(nextSequence(), false))
            send(codec.getConfigs(nextSequence(), listOf(ConfigIds.HEAD_TRACKING)))
        }
        sendAudioModeWrite(mode)
    }

    private fun sendAudioModeWrite(mode: AudioMode) {
        send(codec.setAudioMode(nextSequence(), mode.wire))
        send(codec.getConfigs(nextSequence(), listOf(ConfigIds.AUDIO_MODE)))
    }

    fun setHeadTracking(enabled: Boolean) {
        if (enabled && _state.value.audioMode != AudioMode.XIAOMI) {
            _state.update { it.copy(lastError = "头部追踪仅在小米空间音频下可用") }
            return
        }
        // The 0x68 read-back on this firmware reports the opposite of what the switch means, so the
        // local intent wins and the echo is only used to resync later (e.g. after a reconnect).
        pendingHeadTracking = enabled
        _state.update { it.copy(headTracking = enabled) }
        send(codec.setHeadTracking(nextSequence(), enabled))
        send(codec.getConfigs(nextSequence(), listOf(ConfigIds.HEAD_TRACKING)))
    }

    /** Starts or stops the "find my earbuds" ring and keeps the stop button in sync. */
    fun startFindBuds() = setFindBuds(true)

    private fun applyHeadTracking(enabled: Boolean) {
        val pending = pendingHeadTracking
        if (pending != null) {
            // Echo of our own write: keep the intent, do not let the inverted echo flip the switch.
            pendingHeadTracking = null
            return
        }
        _state.update { it.copy(headTracking = enabled) }
    }

    /** Starts or stops the "find my earbuds" ring; it is a one-shot command, not a state. */
    /**
     * Writes one gesture for a single earbud and reads it back: the firmware never pushes these,
     * so the read is the only confirmation. The other side keeps its current value.
     */
    fun setGesture(type: GestureType, ear: Ear, action: GestureAction) {
        val binding = _state.value.gestures?.get(type)
        val left = if (ear == Ear.LEFT) action.wire else binding?.left ?: action.wire
        val right = if (ear == Ear.RIGHT) action.wire else binding?.right ?: action.wire
        _state.update { current ->
            current.copy(gestures = current.gestures.orEmpty() + (type to GestureBinding(type, left, right)))
        }
        send(codec.writeGesture(nextSequence(), type, left, right))
        send(codec.getConfigs(nextSequence(), listOf(ConfigIds.GESTURES)))
    }

    /** Toggles one bit of the long-press noise cycle per earbud and reads it back. */
    fun toggleLongPressCycle(ear: Ear, bit: Int) {
        val current = _state.value.longPressMask ?: (LongPressMask.ALL to LongPressMask.ALL)
        val left = if (ear == Ear.LEFT) LongPressMask.toggle(current.first, bit) else current.first
        val right = if (ear == Ear.RIGHT) LongPressMask.toggle(current.second, bit) else current.second
        _state.update { it.copy(longPressMask = left to right) }
        send(codec.writeLongPressMask(nextSequence(), left, right))
        send(codec.getConfigs(nextSequence(), listOf(ConfigIds.LONG_GESTURES)))
    }

    /**
     * Asks the earbuds about every configuration id in [range] and lets the replies settle into
     * `extraConfigs`. On a different model this is how we discover ids this firmware supports but
     * the app does not know yet — no HCI capture required.
     */
    /**
     * 分批询问配置项，每批之间留间隔：127 个 id 一次性连发会把通道压满，耳机侧也可能丢应答。
     */
    fun sweepConfigs(range: IntRange = 0x01..0x7F) {
        AppLog.i("BudsSession", "config sweep ${range.first}..${range.last}")
        val chunks = range.chunked(SWEEP_CHUNK)
        val runningScope = scope
        if (runningScope == null) {
            chunks.forEach { send(codec.getConfigs(nextSequence(), it)) }
            return
        }
        sweepJob?.cancel()
        sweepJob = runningScope.launch {
            chunks.forEach { chunk ->
                send(codec.getConfigs(nextSequence(), chunk))
                delay(SWEEP_INTERVAL_MS)
            }
            _state.update { it.copy(lastEvent = "已请求 ${range.count()} 个配置项") }
        }
    }

    /**
     * 查找耳机是一次性命令，但耳机不一定回调「已停止」；界面按钮不能永远停在「响铃中」，
     * 因此到时限自动复位。
     */
    fun setFindBuds(start: Boolean) {
        findBudsJob?.cancel()
        findBudsJob = null
        _state.update { it.copy(findingBuds = start) }
        send(codec.setFindBuds(nextSequence(), start))
        if (!start) return
        val runningScope = scope ?: return
        findBudsJob = runningScope.launch {
            delay(FIND_BUDS_TIMEOUT_MS)
            if (_state.value.findingBuds) {
                _state.update { it.copy(findingBuds = false) }
                send(codec.setFindBuds(nextSequence(), false))
            }
        }
    }

    fun clearTransientMessages() = _state.update { it.copy(lastError = null, lastEvent = null) }

    // ---- internals -------------------------------------------------------------------

    private fun nextSequence(): Byte = sequence.getAndIncrement().toByte()

    private fun send(frame: ByteArray) {
        sink?.invoke(frame)
    }

    private companion object {
        /** One write plus up to two retries before the read-back is treated as authoritative. */
        const val AUDIO_MODE_ATTEMPTS = 3
        const val PRESET_ATTEMPTS = 3

        /** How long the UI keeps the optimistic transparency value before falling back. */
        const val TRANSPARENCY_CONFIRM_TIMEOUT_MS = 1_200L
        const val ANC_CONFIRM_TIMEOUT_MS = 1_500L

        /** 查找耳机自动停止的时限。 */
        const val FIND_BUDS_TIMEOUT_MS = 30_000L

        /** 配置扫描：每批 id 数与批间隔。 */
        const val SWEEP_CHUNK = 8
        const val SWEEP_INTERVAL_MS = 60L
    }
}
