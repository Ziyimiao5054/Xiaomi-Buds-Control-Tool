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

    private fun writeConfig(sequence: Byte, id: Int, vararg values: Int) =
        request(Opcode.SET_CONFIG, sequence, ConfigDictionary.entries.getValue(id).encode(id, values))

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
    fun setAudioMode(sequence: Byte, value: Int) =
        writeConfig(sequence, ConfigIds.AUDIO_MODE_WRITE, value)
    fun setHeadTracking(sequence: Byte, enabled: Boolean) =
        writeConfig(sequence, ConfigIds.HEAD_TRACKING, if (enabled) 1 else 0)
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
            record.cat == 0 && record.body.size == 3 -> listOf(ProtocolEvent.Batteries(buildMap {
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
            if (id == null) emptyList()
            else ConfigDictionary.entries[id]?.decode(record.body.drop(1).map { it.toInt() and 255 })
                ?.takeIf { it.isNotEmpty() }
                ?: listOf(ProtocolEvent.RawConfig(id, record.body.toHex()))
        }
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
    data class AudioModeChanged(val value: Int) : ProtocolEvent
    data class HeadTrackingChanged(val enabled: Boolean) : ProtocolEvent
    data class RawConfig(val id: Int, val hex: String) : ProtocolEvent
    data class RawRecord(val cat: Int, val hex: String) : ProtocolEvent
}
