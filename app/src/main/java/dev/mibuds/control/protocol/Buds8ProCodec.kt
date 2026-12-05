package dev.mibuds.control.protocol

import dev.mibuds.control.data.*
import java.io.ByteArrayOutputStream

/** Independent wire implementation, derived from captures + RE report (§4–8).
 * Existing callers and tests define the public API; no reference implementation is used.
 */
class Buds8ProCodec(private val auth: SaferAuth = SaferAuth()) {
    private fun request(op: Opcode, seq: Byte, payload: ByteArray) =
        BudsFrame.encode(MessageType.PHONE_REQUEST, op, seq, payload)
    private fun reply(op: Opcode, seq: Byte, payload: ByteArray) =
        BudsFrame.encode(MessageType.RESPONSE, op, seq, payload)

    fun startAuthentication(sequence: Byte): Pair<ByteArray, ByteArray> {
        val challenge = auth.newChallenge()
        return request(Opcode.AUTH_CHALLENGE, sequence, byteArrayOf(1) + challenge) to challenge
    }
    fun challengeResponse(sequence: Byte, challenge: ByteArray) =
        reply(Opcode.AUTH_CHALLENGE, sequence, byteArrayOf(1) + auth.computeChallengeResponse(challenge))
    fun authConfirmed(sequence: Byte) = request(Opcode.AUTH_CONFIRM, sequence, byteArrayOf(1, 0))
    fun authConfirmAck(sequence: Byte) = reply(Opcode.AUTH_CONFIRM, sequence, byteArrayOf(1))
    fun ack(opcode: Opcode, sequence: Byte) = reply(opcode, sequence, byteArrayOf())
    fun getDeviceInfo(sequence: Byte) = request(Opcode.GET_DEVICE_INFO, sequence, ByteArray(4) { -1 })
    fun getRunInfo(sequence: Byte) = request(Opcode.GET_DEVICE_RUN_INFO, sequence, ByteArray(4) { -1 })

    fun getConfigs(sequenceStart: Byte, ids: List<Int>): ByteArray = ByteArrayOutputStream().apply {
        ids.forEachIndexed { index, id ->
            require(id in 0..255)
            write(request(Opcode.GET_CONFIG, (sequenceStart + index).toByte(), byteArrayOf(0, id.toByte())))
        }
    }.toByteArray()

    /**
     * Writes a configuration record. An id missing from the dictionary would throw inside the
     * dictionary lookup, which killed the process when `0x1D` was written before it was registered,
     * so an unknown id is logged and produces no frame instead.
     */
    internal fun writeConfig(sequence: Byte, id: Int, vararg values: Int): ByteArray {
        val codec = ConfigDictionary.entries[id]
        if (codec == null) {
            android.util.Log.e("Buds8ProCodec", "write to unregistered config id 0x%02X ignored".format(id))
            return ByteArray(0)
        }
        return request(Opcode.SET_CONFIG, sequence, codec.encode(id, values))
    }

    fun setAncMode(sequence: Byte, mode: AncMode) =
        request(Opcode.ANC, sequence, tlv(4, byteArrayOf(mode.wire.toByte())))
    fun setAncLevel(sequence: Byte, level: Int) =
        writeConfig(sequence, ConfigIds.AMBIENT_LEVEL, 1, AncLevels.coerce(level))
    fun setTransparencyLevel(sequence: Byte, level: TransparencyLevel) =
        writeConfig(sequence, ConfigIds.AMBIENT_LEVEL, 2, level.wire)
    fun setSmartAnc(sequence: Byte, enabled: Boolean) =
        writeConfig(sequence, ConfigIds.SMART_ANC, if (enabled) 1 else 0)
    fun setScene(sequence: Byte, scene: Scene) = writeConfig(sequence, ConfigIds.SCENE, scene.wire)
    fun setAdaptiveSound(sequence: Byte, enabled: Boolean) =
        writeConfig(sequence, ConfigIds.ADAPTIVE_SOUND, if (enabled) 1 else 0)
    fun setSoundMode(sequence: Byte, mode: SoundMode) =
        writeConfig(sequence, ConfigIds.SOUND_MODE, mode.first, mode.second)
    fun setSoundPreset(sequence: Byte, preset: SoundPreset) =
        writeConfig(sequence, ConfigIds.SOUND_PRESET, preset.wire)

    /**
     * Ten-band curve, written as a whole. Captured shape:
     * `24 00 37 05 01 01 0A | (freq BE16, gain) × 10` — the firmware never accepts single bands.
     */
    fun writeEqCurve(sequence: Byte, gains: List<Int>): ByteArray {
        require(gains.size == Eq.BANDS) { "expected ${Eq.BANDS} bands, got ${gains.size}" }
        val body = ByteArrayOutputStream()
        body.write(ConfigIds.EQ_CURVE)
        body.write(0x05)
        body.write(0x01)
        body.write(0x01)
        body.write(0x0A)
        Eq.FREQUENCIES.forEachIndexed { index, frequency ->
            body.write((frequency ushr 8) and 0xFF)
            body.write(frequency and 0xFF)
            body.write(Eq.encodeGain(gains[index]))
        }
        return request(Opcode.SET_CONFIG, sequence, tlv(0, body.toByteArray()))
    }

    /** Reset is its own short command (`06 00 37 04 01 01 01`), not an all-zero curve. */
    fun resetEq(sequence: Byte) =
        request(Opcode.SET_CONFIG, sequence, tlv(0, byteArrayOf(ConfigIds.EQ_CURVE.toByte(), 0x04, 0x01, 0x01, 0x01)))

    /** Gesture write: `05 00 02 <type> <L> <R>`, with 0xFF meaning "leave this side alone". */
    fun writeGesture(sequence: Byte, type: GestureType, left: Int, right: Int): ByteArray {
        require(left in 0..255 && right in 0..255)
        return request(
            Opcode.SET_CONFIG,
            sequence,
            tlv(0, byteArrayOf(ConfigIds.GESTURES.toByte(), type.wire.toByte(), left.toByte(), right.toByte())),
        )
    }

    /** Long-press noise cycle: `03 00 0A <L> <R>`, bit mask per earbud. */
    fun writeLongPressMask(sequence: Byte, left: Int, right: Int): ByteArray {
        require(left in 0..255 && right in 0..255)
        return request(
            Opcode.SET_CONFIG,
            sequence,
            tlv(0, byteArrayOf(ConfigIds.LONG_GESTURES.toByte(), left.toByte(), right.toByte())),
        )
    }

    /** Gesture record: five triples of (type, left, right) in the record body. */
    fun parseGestures(body: ByteArray): List<GestureBinding> {
        if ((body[0].toInt() and 0xFF) != ConfigIds.GESTURES) return emptyList()
        val triples = body.size - 1
        if (triples < 3 || triples % 3 != 0) return emptyList()
        return (0 until triples / 3).mapNotNull { index ->
            val offset = 1 + index * 3
            val type = GestureType.fromWire(body[offset].toInt() and 0xFF) ?: return@mapNotNull null
            GestureBinding(
                type = type,
                left = body[offset + 1].toInt() and 0xFF,
                right = body[offset + 2].toInt() and 0xFF,
            )
        }
    }

    fun parseLongPressMask(body: ByteArray): Pair<Int, Int>? {
        if ((body[0].toInt() and 0xFF) != ConfigIds.LONG_GESTURES || body.size < 3) return null
        return (body[1].toInt() and 0xFF) to (body[2].toInt() and 0xFF)
    }

    /** Reads the ten gains out of a curve record; the bands are always the last 30 bytes. */
    fun parseEqCurve(body: ByteArray): List<Int>? {
        if (body.size < 1 + Eq.BANDS * 3) return null
        if ((body[0].toInt() and 0xFF) != ConfigIds.EQ_CURVE) return null
        val curve = body.copyOfRange(body.size - Eq.BANDS * 3, body.size)
        return List(Eq.BANDS) { index ->
            val gain = curve[index * 3 + 2].toInt() and 0xFF
            Eq.decodeGain(gain)
        }
    }
    fun setAudioMode(sequence: Byte, value: Int) =
        writeConfig(sequence, ConfigIds.AUDIO_MODE_WRITE, value)
    /**
     * Head tracking uses the same inverted flag convention as the wear-detection command
     * (`02 06`: 1 means off), so "enabled" is written as 0 and read back as 0.
     */
    fun setHeadTracking(sequence: Byte, enabled: Boolean) =
        writeConfig(sequence, ConfigIds.HEAD_TRACKING, if (enabled) 0 else 1)
    fun setFindBuds(sequence: Byte, start: Boolean) =
        writeConfig(sequence, ConfigIds.FIND_BUDS, if (start) 1 else 0, 0x03)

    /** The earbuds take a connection-time clock; four big-endian bytes of Unix seconds. */
    fun setDeviceTime(sequence: Byte, epochSeconds: Long): ByteArray {
        val value = epochSeconds.coerceIn(0, 0xFFFFFFFFL).toInt()
        return writeConfig(
            sequence,
            ConfigIds.DEVICE_TIME,
            (value ushr 24) and 0xFF,
            (value ushr 16) and 0xFF,
            (value ushr 8) and 0xFF,
            value and 0xFF,
        )
    }
    fun setCompatFlag(sequence: Byte) = writeConfig(sequence, ConfigIds.COMPAT_FLAG, 1)

    fun parseTlvs(payload: ByteArray): List<Tlv> = buildList {
        val cursor = TlvCursor(payload)
        while (true) add(cursor.next() ?: break)
    }
    fun parseDeviceInfo(payload: ByteArray): ProtocolEvent.DeviceInfo {
        val records = parseTlvs(payload).map(::deviceRecord)
        return ProtocolEvent.DeviceInfo(records.firstOrNull { it.cat == 0 && it.ascii != null }?.ascii, records)
    }
    fun parseRunInfo(payload: ByteArray): ProtocolEvent.RunInfo {
        val records = parseTlvs(payload)
        fun mac(cat: Int) = records.firstOrNull { it.cat == cat && it.body.size == 6 }
            ?.body?.joinToString(":") { "%02X".format(it.toInt() and 255) }
        return ProtocolEvent.RunInfo(mac(0), mac(1), records.map(::deviceRecord))
    }
    private fun deviceRecord(record: Tlv): DeviceRecord {
        val printable = record.body.isNotEmpty() && record.body.all { (it.toInt() and 255) in 32..126 }
        return DeviceRecord(record.cat, record.body.toHex(), if (printable) record.body.toString(Charsets.US_ASCII) else null)
    }
    private fun ambient(body: ByteArray): List<ProtocolEvent> = body.firstOrNull()
        ?.let { AncMode.fromWire(it.toInt() and 255) }
        ?.let { listOf(ProtocolEvent.AmbientMode(it)) } ?: emptyList()

    fun parseStatusReport(payload: ByteArray): List<ProtocolEvent> = parseTlvs(payload).flatMap { record ->
        when {
            record.cat == 4 -> ambient(record.body)
            // 只有形态像电量（每个字节是 0xFF 或 ≤100）才按电量解析，避免把别的三字节配置误读。
            record.cat == 0 && record.body.size == 3 && record.body.all(::looksLikeBattery) -> listOf(
                ProtocolEvent.Batteries(buildMap {
                BatterySlot.ALL.zip(record.body.toList()).forEach { (slot, raw) ->
                    parseBattery(raw)?.let { put(slot, it) }
                }
            }))
            else -> listOf(ProtocolEvent.RawRecord(record.cat, record.body.toHex()))
        }
    }
    fun parseConfigPayload(payload: ByteArray): List<ProtocolEvent> = parseTlvs(payload).flatMap { record ->
        if (record.cat == 4) ambient(record.body)
        else if (record.cat != 0) listOf(ProtocolEvent.RawRecord(record.cat, record.body.toHex()))
        else {
            val id = record.body.firstOrNull()?.let { it.toInt() and 255 }
            when {
                id == null -> emptyList()
                id == ConfigIds.EQ_CURVE -> parseEqCurve(record.body)
                    ?.let { listOf(ProtocolEvent.EqCurveChanged(it)) }
                    ?: listOf(ProtocolEvent.RawConfig(id, record.body.toHex()))
                id == ConfigIds.GESTURES -> parseGestures(record.body)
                    .takeIf { it.isNotEmpty() }
                    ?.let { listOf(ProtocolEvent.GesturesChanged(it)) }
                    ?: listOf(ProtocolEvent.RawConfig(id, record.body.toHex()))
                id == ConfigIds.LONG_GESTURES -> parseLongPressMask(record.body)
                    ?.let { listOf(ProtocolEvent.LongPressMaskChanged(it.first, it.second)) }
                    ?: listOf(ProtocolEvent.RawConfig(id, record.body.toHex()))
                else -> ConfigDictionary.entries[id]?.decode(record.body.drop(1).map { it.toInt() and 255 })
                    ?.takeIf { it.isNotEmpty() }
                    ?: listOf(ProtocolEvent.RawConfig(id, record.body.toHex()))
            }
        }
    }
    /** 电量字节：0xFF 表示缺失，其余低 7 位是百分比。 */
    private fun looksLikeBattery(raw: Byte): Boolean {
        val value = raw.toInt() and 0xFF
        return value == 0xFF || (value and 0x7F) <= 100
    }

    fun parseBattery(raw: Byte): BatteryStatus? {
        val value = raw.toInt() and 255
        return if (value == 255) null else BatteryStatus(value and 127, value and 128 != 0)
    }
}

/** Length includes category, but excludes the length byte. Stop at the first incomplete record. */
private class TlvCursor(private val bytes: ByteArray) {
    private var position = 0
    fun next(): Tlv? {
        if (position >= bytes.size) return null
        val length = bytes[position++].toInt() and 255
        if (length < 1 || length > bytes.size - position) {
            position = bytes.size
            return null
        }
        val end = position + length
        val category = bytes[position++].toInt() and 255
        return Tlv(category, bytes.copyOfRange(position, end)).also { position = end }
    }
}

internal fun tlv(category: Int, body: ByteArray): ByteArray {
    require(body.size <= 254)
    return byteArrayOf((body.size + 1).toByte(), category.toByte()) + body
}

data class Tlv(val cat: Int, val body: ByteArray)

sealed interface ProtocolEvent {
    data class DeviceInfo(val productString: String?, val records: List<DeviceRecord>) : ProtocolEvent
    data class RunInfo(val macLeft: String?, val macRight: String?, val records: List<DeviceRecord>) : ProtocolEvent
    data class Batteries(val batteries: Map<BatterySlot, BatteryStatus>) : ProtocolEvent
    data class AmbientMode(val mode: AncMode) : ProtocolEvent
    data class AmbientLevel(val mode: AncMode, val level: Int) : ProtocolEvent
    data class Wear(val state: WearState) : ProtocolEvent
    data class SmartAnc(val enabled: Boolean) : ProtocolEvent
    data class SceneChanged(val scene: Scene?) : ProtocolEvent
    data class AdaptiveSound(val enabled: Boolean) : ProtocolEvent
    data class SoundModeChanged(val mode: SoundMode) : ProtocolEvent
    data class SoundPresetChanged(val preset: SoundPreset?) : ProtocolEvent
    data class EqCurveChanged(val gains: List<Int>) : ProtocolEvent
    data class GesturesChanged(val bindings: List<GestureBinding>) : ProtocolEvent
    data class LongPressMaskChanged(val left: Int, val right: Int) : ProtocolEvent
    data class FirmwareVersion(val version: String) : ProtocolEvent
    data class MultipointChanged(val enabled: Boolean) : ProtocolEvent
    data class AudioModeChanged(val value: Int) : ProtocolEvent
    data class HeadTrackingChanged(val enabled: Boolean) : ProtocolEvent
    data class RawConfig(val id: Int, val hex: String) : ProtocolEvent
    data class RawRecord(val cat: Int, val hex: String) : ProtocolEvent
}
