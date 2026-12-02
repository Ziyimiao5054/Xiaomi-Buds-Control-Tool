package dev.mibuds.control.protocol

import dev.mibuds.control.data.AncLevels
import dev.mibuds.control.data.AncMode
import dev.mibuds.control.data.BatterySlot
import dev.mibuds.control.data.Scene
import dev.mibuds.control.data.SoundMode
import dev.mibuds.control.data.TransparencyLevel
import dev.mibuds.control.data.WearState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Codec tests for REDMI Buds 8 Pro.
 *
 * Every expected byte string is written the way the RE report writes it
 * (`reports/redmi-buds-8-pro-RE-report.md` §8), so a mismatch points at a real dictionary error
 * rather than at a test convention.
 */
class Buds8ProCodecTest {

    private val codec = Buds8ProCodec()

    private fun payloadOf(frame: ByteArray): String = BudsFrame.decode(frame).payload.toHex()

    // ---- writes ----------------------------------------------------------------------

    @Test
    fun `anc mode uses the category-4 TLV`() {
        assertEquals("020401", payloadOf(codec.setAncMode(0, AncMode.NOISE_CANCELLING)))
        assertEquals("020402", payloadOf(codec.setAncMode(0, AncMode.TRANSPARENCY)))
        assertEquals("020400", payloadOf(codec.setAncMode(0, AncMode.OFF)))
    }

    @Test
    fun `anc depth is the continuous 0 to 19 scale`() {
        assertEquals("04000b01" + "00", payloadOf(codec.setAncLevel(0, AncLevels.LIGHT)))
        assertEquals("04000b01" + "0a", payloadOf(codec.setAncLevel(0, AncLevels.BALANCED)))
        assertEquals("04000b01" + "13", payloadOf(codec.setAncLevel(0, AncLevels.DEEP)))
        // Out-of-range input is clamped, never wrapped into a different level.
        assertEquals("04000b01" + "13", payloadOf(codec.setAncLevel(0, 200)))
    }

    @Test
    fun `transparency level and scene use their own ids`() {
        assertEquals("04000b0202", payloadOf(codec.setTransparencyLevel(0, TransparencyLevel.AMBIENT)))
        assertEquals("03006702", payloadOf(codec.setScene(0, Scene.TRANSIT)))
        assertEquals("03006700", payloadOf(codec.setScene(0, Scene.OFF)))
    }

    @Test
    fun `smart anc adaptive sound and compat flag`() {
        assertEquals("03006601", payloadOf(codec.setSmartAnc(0, true)))
        assertEquals("03002900", payloadOf(codec.setAdaptiveSound(0, false)))
        assertEquals("03007601", payloadOf(codec.setCompatFlag(0)))
    }

    @Test
    fun `sound mode carries two bytes`() {
        assertEquals("0400360101", payloadOf(codec.setSoundMode(0, SoundMode(0x01, 0x01))))
    }

    @Test
    fun `session token write takes four bytes`() {
        val token = byteArrayOf(0x6B, 0x0F, 0xD9.toByte(), 0xF9.toByte())
        // Raw capture (app-handshake, also manual-1641):
        // FE DC BA C4 F2 00 08 1D 06 00 28 6B 0F D9 F9 EF.
        // TLV length counts category + id + four token bytes = 6, not 5.
        assertEquals("0600286b0fd9f9", payloadOf(codec.setSessionToken(0, token)))
    }

    @Test
    fun `every earbud push can be acknowledged with an empty response`() {
        val ack = codec.ack(Opcode.EARBUDS_EVENT_07, 0x05)
        val decoded = BudsFrame.decode(ack)
        assertEquals(MessageType.RESPONSE, decoded.type)
        assertEquals(Opcode.EARBUDS_EVENT_07, decoded.opcode)
        assertEquals(0x05.toByte(), decoded.sequence)
        assertEquals(0, decoded.payload.size)
        assertEquals(10, ack.size) // 8 + len(2)
    }

    // ---- parsing ---------------------------------------------------------------------

    @Test
    fun `status report battery trio`() {
        // 04 00 64 e4 55 -> L 100 %, R 100 % charging, case 85 %
        val events = codec.parseStatusReport("040064e455".hexToBytes())
        val batteries = events.filterIsInstance<ProtocolEvent.Batteries>().single().batteries

        assertEquals(100, batteries[BatterySlot.LEFT]?.level)
        assertEquals(false, batteries[BatterySlot.LEFT]?.charging)
        assertEquals(100, batteries[BatterySlot.RIGHT]?.level)
        assertEquals(true, batteries[BatterySlot.RIGHT]?.charging)
        assertEquals(85, batteries[BatterySlot.CASE]?.level)
    }

    @Test
    fun `status report ambient mode uses category 4`() {
        val events = codec.parseStatusReport("020400".hexToBytes())
        assertEquals(
            AncMode.OFF,
            events.filterIsInstance<ProtocolEvent.AmbientMode>().single().mode,
        )
    }

    @Test
    fun `config payload decodes anc level with its mode`() {
        val events = codec.parseConfigPayload("04000b010a".hexToBytes())
        assertEquals(
            AncMode.NOISE_CANCELLING,
            events.filterIsInstance<ProtocolEvent.AmbientMode>().single().mode,
        )
        val level = events.filterIsInstance<ProtocolEvent.AmbientLevel>().single()
        assertEquals(AncMode.NOISE_CANCELLING, level.mode)
        assertEquals(10, level.level)
    }

    @Test
    fun `wear mask bits follow the report table`() {
        fun wear(hex: String): WearState =
            codec.parseConfigPayload(("03000c$hex").hexToBytes())
                .filterIsInstance<ProtocolEvent.Wear>()
                .single()
                .state

        // bit0 right-in-case, bit1 left-in-case, bit2 right-worn, bit3 left-worn, bit4 lid
        val bothInCase = wear("03")
        assertEquals(true, bothInCase.rightInCase)
        assertEquals(true, bothInCase.leftInCase)
        assertEquals(false, bothInCase.rightWorn)

        val rightOnly = wear("01")
        assertEquals(true, rightOnly.rightInCase)
        assertEquals(false, rightOnly.leftInCase)

        val leftWorn = wear("09")
        assertEquals(true, leftWorn.rightInCase)
        assertEquals(true, leftWorn.leftWorn)
        assertEquals(false, leftWorn.rightWorn)

        assertEquals(true, wear("08").leftWorn)
        val bothWorn = wear("0c")
        assertEquals(true, bothWorn.rightWorn)
        assertEquals(true, bothWorn.leftWorn)
        assertEquals(false, bothWorn.rightInCase)

        val lidClosed = wear("13")
        assertEquals(true, lidClosed.lidClosed)
        assertEquals(true, lidClosed.rightInCase)
        assertEquals(true, lidClosed.leftInCase)
    }

    @Test
    fun `device info exposes the product string`() {
        val ascii = "vela os earbuds".toByteArray(Charsets.US_ASCII)
        val payload = byteArrayOf(
            (ascii.size + 1).toByte(), 0x00,
        ) + ascii + byteArrayOf(
            0x05, 0x01, 0x12, 0x37, 0x12, 0x37,
            0x02, 0x02, 0xE4.toByte(),
        )

        val info = codec.parseDeviceInfo(payload)
        assertEquals("vela os earbuds", info.productString)
        assertEquals(3, info.records.size)
        assertEquals(0x01, info.records[1].cat)
        assertEquals("12371237", info.records[1].hex)
    }

    @Test
    fun `run info exposes both earbud macs`() {
        val left = byteArrayOf(0x24, 0xB2.toByte(), 0x31, 0xDD.toByte(), 0xC0.toByte(), 0xEE.toByte())
        val right = byteArrayOf(0x24, 0xB2.toByte(), 0x31, 0xDD.toByte(), 0xC0.toByte(), 0xEF.toByte())
        val payload = byteArrayOf(0x07, 0x00) + left + byteArrayOf(0x07, 0x01) + right

        val info = codec.parseRunInfo(payload)
        assertEquals("24:B2:31:DD:C0:EE", info.macLeft)
        assertEquals("24:B2:31:DD:C0:EF", info.macRight)
    }

    @Test
    fun `unknown configuration id keeps its raw bytes`() {
        val events = codec.parseConfigPayload("03004700".hexToBytes())
        val raw = events.filterIsInstance<ProtocolEvent.RawConfig>().single()
        assertEquals(0x47, raw.id)
        assertEquals("4700", raw.hex)
    }

    @Test
    fun `malformed tlv stops without throwing`() {
        // Declares 9 bytes but only 2 follow.
        val events = codec.parseConfigPayload(byteArrayOf(0x09, 0x00, 0x02))
        assertTrue(events.isEmpty())
        assertNull(codec.parseBattery(0xFF.toByte()))
    }

    @Test
    fun `sound mode and adaptive sound records`() {
        val events = codec.parseConfigPayload("040036010103002901".hexToBytes())
        assertEquals(SoundMode(1, 1), events.filterIsInstance<ProtocolEvent.SoundModeChanged>().single().mode)
        assertEquals(true, events.filterIsInstance<ProtocolEvent.AdaptiveSound>().single().enabled)
    }
}
