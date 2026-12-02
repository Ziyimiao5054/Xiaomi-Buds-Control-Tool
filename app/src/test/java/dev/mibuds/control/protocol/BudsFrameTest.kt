package dev.mibuds.control.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Framing tests. Expected byte strings come from the reference Java `Message.encode()` run,
 * so a regression in the length field or in the response zero-byte is caught immediately.
 */
class BudsFrameTest {

    @Test
    fun `accumulator skips a frame with an unknown type and keeps the next one`() {
        // Header and length are valid, but 0x87 is not a message type this firmware uses.
        val bogus = "fedcba8702000300aabbef".hexToBytes()
        val good = BudsFrame.encode(MessageType.PHONE_REQUEST, Opcode.GET_DEVICE_INFO, 0x01, byteArrayOf(0x00))
        val frames = BudsFrame.Accumulator().feed(bogus + good)
        assertEquals(1, frames.size)
        assertEquals(Opcode.GET_DEVICE_INFO, frames[0].opcode)
        assertEquals(0x01.toByte(), frames[0].sequence)
    }

    @Test
    fun `accumulator discards pure noise between frames`() {
        val good = BudsFrame.encode(MessageType.PHONE_REQUEST, Opcode.GET_CONFIG, 0x00, "0002".hexToBytes())
        val frames = BudsFrame.Accumulator().feed("11223344".hexToBytes() + good)
        assertEquals(1, frames.size)
        assertEquals(Opcode.GET_CONFIG, frames[0].opcode)
    }

    @Test
    fun `anc request matches reference bytes`() {
        val frame = BudsFrame.encode(
            MessageType.PHONE_REQUEST,
            Opcode.ANC,
            0x07,
            byteArrayOf(0x02, 0x04, 0x01),
        )
        assertEquals("fedcbac408000407020401ef", frame.toHex())
    }

    @Test
    fun `set config request matches reference bytes`() {
        val frame = BudsFrame.encode(
            MessageType.PHONE_REQUEST,
            Opcode.SET_CONFIG,
            0x09,
            byteArrayOf(0x03, 0x00, 0x07, 0x0A),
        )
        assertEquals("fedcbac4f20005090300070aef", frame.toHex())
    }

    @Test
    fun `auth challenge request matches reference bytes`() {
        // Same payload the reference Java harness encoded: 17 bytes, 0x01..0x11.
        val payload = ByteArray(17) { (it + 1).toByte() }
        val frame = BudsFrame.encode(
            MessageType.PHONE_REQUEST,
            Opcode.AUTH_CHALLENGE,
            0x00,
            payload,
        )
        assertEquals("fedcbac4500012000102030405060708090a0b0c0d0e0f1011ef", frame.toHex())
    }

    @Test
    fun `empty response carries the extra zero byte`() {
        val frame = BudsFrame.encode(
            MessageType.RESPONSE,
            Opcode.REPORT_STATUS,
            0x02,
            ByteArray(0),
        )
        assertEquals("fedcba040e00020002ef", frame.toHex())
    }

    @Test
    fun `notify round trip keeps sequence and payload`() {
        val frame = BudsFrame.encode(
            MessageType.EARBUDS_NOTIFY,
            Opcode.REPORT_STATUS,
            0x02,
            byteArrayOf(0x01, 0x00, 0x05),
        )
        assertEquals("fedcbac70e000402010005ef", frame.toHex())

        val decoded = BudsFrame.decode(frame)
        assertEquals(MessageType.EARBUDS_NOTIFY, decoded.type)
        assertEquals(Opcode.REPORT_STATUS, decoded.opcode)
        assertEquals(0x02.toByte(), decoded.sequence)
        assertEquals("010005", decoded.payload.toHex())
    }

    @Test
    fun `frame size is eight plus the length field`() {
        listOf(
            BudsFrame.encode(MessageType.PHONE_REQUEST, Opcode.ANC, 0x01, byteArrayOf(0x02, 0x04, 0x00)),
            BudsFrame.encode(MessageType.RESPONSE, Opcode.REPORT_STATUS, 0x02, ByteArray(0)),
            BudsFrame.encode(MessageType.EARBUDS_NOTIFY, Opcode.GET_CONFIG, 0x03, byteArrayOf(0x01)),
        ).forEach { frame ->
            val lengthField = ((frame[5].toInt() and 0xFF) shl 8) or (frame[6].toInt() and 0xFF)
            assertEquals(8 + lengthField, frame.size)
            assertEquals(frame.size, BudsFrame.frameSizeAt(frame, 0))
        }
    }

    @Test
    fun `buds 8 pro event opcode is framed like any other`() {
        val frame = BudsFrame.encode(
            MessageType.EARBUDS_NOTIFY,
            Opcode.EARBUDS_EVENT_07,
            0x00,
            byteArrayOf(0x00),
        )
        // EARBUDS_NOTIFY carries bit 0x40, so it is framed with request semantics:
        // no reserved zero byte, len = payload + 1, total = 8 + len = 10.
        assertEquals("fedcbac70700020000ef", frame.toHex())

        val decoded = BudsFrame.decode(frame)
        assertEquals(Opcode.EARBUDS_EVENT_07, decoded.opcode)
        assertEquals("00", decoded.payload.toHex())
    }

    @Test
    fun `accumulator reassembles a frame split across reads`() {
        val frame = BudsFrame.encode(
            MessageType.EARBUDS_NOTIFY,
            Opcode.GET_CONFIG,
            0x03,
            byteArrayOf(0x01, 0x02),
        )
        val accumulator = BudsFrame.Accumulator()
        assertTrue(accumulator.feed(frame.copyOfRange(0, 5)).isEmpty())
        val messages = accumulator.feed(frame.copyOfRange(5, frame.size))
        assertEquals(1, messages.size)
        assertEquals(Opcode.GET_CONFIG, messages[0].opcode)
    }

    @Test
    fun `accumulator splits piggybacked frames and skips garbage`() {
        val first = BudsFrame.encode(MessageType.EARBUDS_NOTIFY, Opcode.GET_CONFIG, 1, byteArrayOf(0x01, 0x02))
        val second = BudsFrame.encode(MessageType.EARBUDS_NOTIFY, Opcode.REPORT_STATUS, 2, byteArrayOf(0x00, 0x00))
        val garbage = byteArrayOf(0x00, 0x11, 0x22)
        val messages = BudsFrame.Accumulator().feed(garbage + first + second)

        assertEquals(2, messages.size)
        assertEquals(Opcode.GET_CONFIG, messages[0].opcode)
        assertEquals(Opcode.REPORT_STATUS, messages[1].opcode)
    }
}
