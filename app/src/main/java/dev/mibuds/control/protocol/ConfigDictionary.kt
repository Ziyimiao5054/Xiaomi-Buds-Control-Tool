package dev.mibuds.control.protocol

import dev.mibuds.control.data.*

// Independent configuration dictionary, derived from captures + RE report (§8–10).
object ConfigIds {
    const val GESTURES = 0x02
    const val LONG_GESTURES = 0x0A
    const val AMBIENT_LEVEL = 0x0B
    const val WEAR = 0x0C
    const val SESSION_TOKEN = 0x28
    const val ADAPTIVE_SOUND = 0x29
    const val SOUND_MODE = 0x36
    const val EQ_CURVE = 0x37
    const val SMART_ANC = 0x66
    const val SCENE = 0x67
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
        ConfigIds.SESSION_TOKEN to ConfigCodec(4),
        ConfigIds.COMPAT_FLAG to ConfigCodec(1),
    )
}
