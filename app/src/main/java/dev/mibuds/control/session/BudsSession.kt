package dev.mibuds.control.session

import dev.mibuds.control.data.AncLevels
import dev.mibuds.control.data.AncMode
import dev.mibuds.control.data.BudsUiState
import dev.mibuds.control.data.ConnectionPhase
import dev.mibuds.control.data.Scene
import dev.mibuds.control.data.SoundMode
import dev.mibuds.control.data.TransparencyLevel
import dev.mibuds.control.protocol.Buds8ProCodec
import dev.mibuds.control.protocol.BudsMessage
import dev.mibuds.control.protocol.ConfigIds
import dev.mibuds.control.protocol.MessageType
import dev.mibuds.control.protocol.Opcode
import dev.mibuds.control.protocol.ProtocolEvent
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
) {
    private val _state = MutableStateFlow(BudsUiState())
    val state: StateFlow<BudsUiState> = _state.asStateFlow()

    private var sink: ((ByteArray) -> Unit)? = null
    private var sequence: Byte = 0
    private var initialized = false

    fun attach(sink: (ByteArray) -> Unit) {
        this.sink = sink
    }

    fun detach() {
        sink = null
    }

    fun onConnected(name: String?, address: String?) {
        sequence = 0
        initialized = false
        _state.value = BudsUiState(
            connection = ConnectionPhase.Handshaking,
            deviceName = name,
            address = address,
        )
        val (frame, _) = codec.startAuthentication(nextSequence())
        send(frame)
    }

    fun onDisconnected(reason: String?) {
        initialized = false
        _state.update {
            it.copy(
                connection = if (reason == null) ConnectionPhase.Idle else ConnectionPhase.Failed,
                lastError = reason,
            )
        }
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

            null -> _state.update {
                it.copy(
                    lastEvent = "未知操作码 0x%02X：%s".format(
                        message.opcodeCode.toInt() and 0xFF,
                        message.payload.joinToString("") { b -> "%02x".format(b.toInt() and 0xFF) },
                    ),
                )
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
        send(codec.getDeviceInfo(nextSequence()))
        send(codec.getRunInfo(nextSequence()))
        send(codec.getConfigs(nextSequence(), BudsUiState.CONFIG_IDS))
    }

    // ---- event application -----------------------------------------------------------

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
                val forcedByScene = event.mode == AncMode.OFF &&
                    current.scene != null && current.scene != Scene.OFF &&
                    current.ancMode != AncMode.OFF
                current.copy(
                    ancMode = event.mode,
                    lastEvent = if (forcedByScene) "场景生效：耳机已强制关闭降噪" else current.lastEvent,
                )
            }

            is ProtocolEvent.AmbientLevel -> _state.update { current ->
                when (event.mode) {
                    // Level only means something for the mode it arrived with (report §11.3).
                    AncMode.NOISE_CANCELLING -> current.copy(
                        ancLevel = AncLevels.coerce(event.level),
                        ancLevelKnown = true,
                    )

                    AncMode.TRANSPARENCY -> current.copy(
                        transparencyLevel = TransparencyLevel.fromWire(event.level),
                    )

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

    fun setAncMode(mode: AncMode) {
        val current = _state.value
        if (current.scene != null && current.scene != Scene.OFF) {
            _state.update { it.copy(lastError = "场景开启时模式由耳机接管，请先关闭场景") }
            return
        }
        send(codec.setAncMode(nextSequence(), mode))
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

    fun setTransparencyLevel(level: TransparencyLevel) =
        send(codec.setTransparencyLevel(nextSequence(), level))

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

    fun setAdaptiveSound(enabled: Boolean) {
        _state.update { it.copy(adaptiveSound = enabled) }
        send(codec.setAdaptiveSound(nextSequence(), enabled))
        send(codec.getConfigs(nextSequence(), listOf(ConfigIds.ADAPTIVE_SOUND)))
    }

    fun setSoundMode(mode: SoundMode) = send(codec.setSoundMode(nextSequence(), mode))

    fun refreshConfigs() = send(codec.getConfigs(nextSequence(), BudsUiState.CONFIG_IDS))

    /**
     * Experimental: the stock app writes a per-session 4-byte token on every connect
     * (report §10). Never sent automatically — call only from an explicit experiment.
     */
    fun sendSessionToken(token: ByteArray) = send(codec.setSessionToken(nextSequence(), token))

    /** Experimental: `0x76 = 01`, also sent once per connection by the stock app. */
    fun sendCompatFlag() = send(codec.setCompatFlag(nextSequence()))

    fun clearTransientMessages() = _state.update { it.copy(lastError = null, lastEvent = null) }

    // ---- internals -------------------------------------------------------------------

    private fun nextSequence(): Byte {
        val current = sequence
        sequence = (sequence + 1).toByte()
        return current
    }

    private fun send(frame: ByteArray) {
        sink?.invoke(frame)
    }
}
