package dev.mibuds.control.protocol

import dev.mibuds.control.data.*

// Independent configuration dictionary, derived from captures + RE report (§8–10).
object ConfigIds {
    const val GESTURES = 0x02
    const val SOUND_PRESET = 0x07
    const val FIND_BUDS = 0x09
    const val LONG_GESTURES = 0x0A
    const val AMBIENT_LEVEL = 0x0B
    const val WEAR = 0x0C
    /** Write port for the audio mode; the same state is read back through [AUDIO_MODE]. */
    const val AUDIO_MODE_WRITE = 0x1D
    const val AUDIO_MODE = 0x1E
    /** Connection-time clock sync: four big-endian bytes of Unix seconds. */
    const val DEVICE_TIME = 0x28
    const val ADAPTIVE_SOUND = 0x29
    const val SOUND_MODE = 0x36
    const val EQ_CURVE = 0x37
    const val SMART_ANC = 0x66
    const val SCENE = 0x67
    const val HEAD_TRACKING = 0x68
    const val COMPAT_FLAG = 0x76
}

internal class ConfigCodec(
    private val width: Int,
    private val read: (List<Int>) -> List<ProtocolEvent> = { emptyList() },
) {
    fun encode(id: Int, values: IntArray): ByteArray {
        require(values.size == width && values.all { it in 0..255 })
        return tlv(0, byteArrayOf(id.toByte()) + values.map(Int::toByte).toByteArray())
    }
    fun decode(values: List<Int>): List<ProtocolEvent> = if (values.size == width) read(values) else emptyList()
}

internal object ConfigDictionary {
    val entries: Map<Int, ConfigCodec> = mapOf(
        ConfigIds.AMBIENT_LEVEL to ConfigCodec(2) { values ->
            AncMode.fromWire(values[0])?.let { mode ->
                listOf(ProtocolEvent.AmbientMode(mode), ProtocolEvent.AmbientLevel(mode, values[1]))
            } ?: emptyList()
        },
        ConfigIds.WEAR to ConfigCodec(1) { listOf(ProtocolEvent.Wear(WearState.fromMask(it.single()))) },
        ConfigIds.ADAPTIVE_SOUND to ConfigCodec(1) { listOf(ProtocolEvent.AdaptiveSound(it.single() != 0)) },
        ConfigIds.SMART_ANC to ConfigCodec(1) { listOf(ProtocolEvent.SmartAnc(it.single() != 0)) },
        ConfigIds.SCENE to ConfigCodec(1) { listOf(ProtocolEvent.SceneChanged(Scene.fromWire(it.single()))) },
        ConfigIds.SOUND_MODE to ConfigCodec(2) { listOf(ProtocolEvent.SoundModeChanged(SoundMode(it[0], it[1]))) },
        ConfigIds.AUDIO_MODE to ConfigCodec(1) { listOf(ProtocolEvent.AudioModeChanged(it.single())) },
        // Write-only port: no read-back on 0x1D itself, the state comes from 0x1E.
        ConfigIds.AUDIO_MODE_WRITE to ConfigCodec(1),
        /** Inverted flag on this firmware: 0 means tracking on, 1 means off. */
        ConfigIds.HEAD_TRACKING to ConfigCodec(1) { listOf(ProtocolEvent.HeadTrackingChanged(it.single() == 0)) },
        ConfigIds.FIND_BUDS to ConfigCodec(2),
        ConfigIds.SOUND_PRESET to ConfigCodec(1) { listOf(ProtocolEvent.SoundPresetChanged(SoundPreset.fromWire(it.single()))) },
        ConfigIds.DEVICE_TIME to ConfigCodec(4),
        ConfigIds.COMPAT_FLAG to ConfigCodec(1),
    )
}
