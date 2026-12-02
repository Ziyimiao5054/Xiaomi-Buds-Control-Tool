package dev.mibuds.control.protocol

import dev.mibuds.control.data.Eq
import dev.mibuds.control.data.SoundPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Sound-domain frames, checked byte for byte against the EQ capture (`captures/eq-2218`).
 */
class EqAndPresetTest {

    private val codec = Buds8ProCodec()

    private fun payloadOf(frame: ByteArray): String = BudsFrame.decode(frame).payload.toHex()

    @Test
    fun `preset write is a one byte config`() {
        assertEquals("03000705", payloadOf(codec.setSoundPreset(0, SoundPreset.BASS)))
        assertEquals("0300070a", payloadOf(codec.setSoundPreset(0, SoundPreset.CUSTOM)))
    }

    @Test
    fun `curve write matches the captured frame`() {
        // First frame of captures/eq-2218: 62 +2, 125 −4, 250 −4, 500 −1, 1k +2, 2k +1,
        // 4k +1, 8k −2, 12k +1, 16k +1.
        val gains = listOf(2, -4, -4, -1, 2, 1, 1, -2, 1, 1)
        assertEquals(
            "2400370501010a003e02007d8400fa8401f48103e80207d0010fa0011f40822ee0013e8001",
            payloadOf(codec.writeEqCurve(0, gains)),
        )
    }

    @Test
    fun `reset uses the short command and carries no curve`() {
        assertEquals("06003704010101", payloadOf(codec.resetEq(0)))
    }

    @Test
    fun `curve read is decoded from the trailing thirty bytes`() {
        // Header shape from the capture: id 37, then 01 0a 06 06 00 00 0a, then the bands.
        val bands = intArrayOf(
            0x00, 0x3E, 0x02,
            0x00, 0x7D, 0x82,
            0x00, 0xFA, 0x84,
            0x01, 0xF4, 0x01,
            0x03, 0xE8, 0x02,
            0x07, 0xD0, 0x01,
            0x0F, 0xA0, 0x00,
            0x1F, 0x40, 0x81,
            0x2E, 0xE0, 0x05,
            0x3E, 0x80, 0x80,
        ).map { it.toByte() }
        val body = byteArrayOf(0x37, 0x01, 0x0A, 0x06, 0x06, 0x00, 0x00, 0x0A) + bands
        assertEquals(listOf(2, -2, -4, 1, 2, 1, 0, -1, 5, 0), codec.parseEqCurve(body))
    }

    @Test
    fun `gain encoding is sign magnitude`() {
        assertEquals(0x00, Eq.encodeGain(0))
        assertEquals(0x04, Eq.encodeGain(4))
        assertEquals(0x85, Eq.encodeGain(-5))
        assertEquals(-5, Eq.decodeGain(0x85))
        assertEquals(4, Eq.decodeGain(0x04))
        assertEquals(0, Eq.decodeGain(0x80) + 0)
    }

    @Test
    fun `short curve record is refused instead of guessed`() {
        assertNull(codec.parseEqCurve(byteArrayOf(0x37, 0x01, 0x0A)))
        assertTrue(Eq.flat().all { it == 0 })
    }
}
