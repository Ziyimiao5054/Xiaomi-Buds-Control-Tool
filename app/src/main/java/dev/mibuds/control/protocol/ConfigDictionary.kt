package dev.mibuds.control.protocol

import dev.mibuds.control.data.*

// Independent configuration dictionary, derived from captures + RE report (§8–10).
object ConfigIds {
    /** 双设备连接（multipoint）：00 关 / 01 开，无推送，只能读回确认。 */
    const val MULTIPOINT = 0x04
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
    /** Four bytes of BCD nibbles, e.g. `12 37 12 37` = 1.2.3.7. */
    const val FIRMWARE = 0x47
    const val COMPAT_FLAG = 0x76
}

internal class ConfigCodec(
    private val width: Int,
    /** Some ids are pushed with extra trailing bytes; the reader decides what to keep. */
    private val maxWidth: Int = width,
    /** Some ids answer with fewer bytes than the write width; the reader handles the short form. */
    private val minWidth: Int = width,
    private val read: (List<Int>) -> List<ProtocolEvent> = { emptyList() },
) {
    fun encode(id: Int, values: IntArray): ByteArray {
        require(values.size == width && values.all { it in 0..255 })
        return tlv(0, byteArrayOf(id.toByte()) + values.map(Int::toByte).toByteArray())
    }
    fun decode(values: List<Int>): List<ProtocolEvent> =
        if (values.size in minWidth..maxWidth) read(values) else emptyList()
}

internal object ConfigDictionary {
    val entries: Map<Int, ConfigCodec> = mapOf(
        // 写入是 (模式, 档位) 两字节；读回可能只带模式，此时只更新模式、档位保持未知。
        ConfigIds.AMBIENT_LEVEL to ConfigCodec(2, maxWidth = 2, minWidth = 1) { values ->
            val mode = AncMode.fromWire(values[0])
            when {
                mode == null -> emptyList()
                values.size >= 2 -> listOf(
                    ProtocolEvent.AmbientMode(mode),
                    ProtocolEvent.AmbientLevel(mode, values[1]),
                )
                else -> listOf(ProtocolEvent.AmbientMode(mode))
            }
        },
        ConfigIds.WEAR to ConfigCodec(1) { listOf(ProtocolEvent.Wear(WearState.fromMask(it.single()))) },
        ConfigIds.ADAPTIVE_SOUND to ConfigCodec(1) { listOf(ProtocolEvent.AdaptiveSound(it.single() != 0)) },
        ConfigIds.SMART_ANC to ConfigCodec(1) { listOf(ProtocolEvent.SmartAnc(it.single() != 0)) },
        // 场景以两种长度出现：读取回 1 个值字节，通知额外带一个字节（疑似来源），此处只取第一个。
        ConfigIds.SCENE to ConfigCodec(1, maxWidth = 2) { values ->
            listOf(ProtocolEvent.SceneChanged(Scene.fromWire(values.first())))
        },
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
        ConfigIds.MULTIPOINT to ConfigCodec(1) { values ->
            listOf(ProtocolEvent.MultipointChanged(values.single() != 0))
        },
        ConfigIds.FIRMWARE to ConfigCodec(4) { values ->
            listOf(ProtocolEvent.FirmwareVersion(firmwareString(values)))
        },
    )

    /**
     * `12 37` → "1.2.3.7": each BCD nibble is one version component. The record is four bytes on
     * hardware and the second pair repeats the first (one copy per earbud), so only the first two
     * bytes are used.
     */
    private fun firmwareString(values: List<Int>): String =
        values.take(2)
            .flatMap { value -> listOf((value shr 4) and 0x0F, value and 0x0F) }
            .joinToString(".") { "%X".format(it) }
}
