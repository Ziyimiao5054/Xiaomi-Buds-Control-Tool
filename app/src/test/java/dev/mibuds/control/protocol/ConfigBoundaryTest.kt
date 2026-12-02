package dev.mibuds.control.protocol

import dev.mibuds.control.data.AncMode
import dev.mibuds.control.data.Scene
import org.junit.Assert.*
import org.junit.Test

/** Boundary contracts for untrusted device payloads; existing oracle tests remain unchanged. */
class ConfigBoundaryTest {
    private val codec = Buds8ProCodec()

    @Test fun `scene arrives with one or two value bytes`() {
        // GET reply: id + one byte. Notify: id + scene + one extra byte (captured on hardware).
        assertEquals(
            ProtocolEvent.SceneChanged(Scene.OFF),
            codec.parseConfigPayload("03006700".hexToBytes()).single(),
        )
        assertEquals(
            ProtocolEvent.SceneChanged(Scene.OFF),
            codec.parseConfigPayload("0400670002".hexToBytes()).single(),
        )
    }

    @Test fun `firmware record decodes BCD nibbles`() {
        assertEquals(
            ProtocolEvent.FirmwareVersion("1.2.3.7"),
            codec.parseConfigPayload("06004712371237".hexToBytes()).single(),
        )
    }

    @Test fun `complete records survive a truncated tail`() {
        val events = codec.parseConfigPayload("03006601090002".hexToBytes())
        assertEquals(listOf(ProtocolEvent.SmartAnc(true)), events)
    }

    @Test fun `short known records stay raw and do not consume following record`() {
        val events = codec.parseConfigPayload("02000b03002901".hexToBytes())
        assertEquals(ProtocolEvent.RawConfig(0x0B, "0b"), events[0])
        assertEquals(ProtocolEvent.AdaptiveSound(true), events[1])
    }

    @Test fun `unknown categories and ids retain unsigned bytes`() {
        val events = codec.parseConfigPayload("0380feff0300ff80".hexToBytes())
        assertEquals(ProtocolEvent.RawRecord(128, "feff"), events[0])
        assertEquals(ProtocolEvent.RawConfig(255, "ff80"), events[1])
    }

    @Test fun `status categories distinguish mode from battery including unknown slots`() {
        val events = codec.parseStatusReport("0204020400ffe455".hexToBytes())
        assertEquals(ProtocolEvent.AmbientMode(AncMode.TRANSPARENCY), events[0])
        assertEquals(2, (events[1] as ProtocolEvent.Batteries).batteries.size)
    }

    @Test fun `zero length ends malformed payload without reinterpreting the tail`() {
        assertTrue(codec.parseConfigPayload("0003006601".hexToBytes()).isEmpty())
    }

    @Test fun `all single record truncations are safe`() {
        val payload = "04000b0113".hexToBytes()
        for (size in 0 until payload.size) {
            assertTrue(codec.parseConfigPayload(payload.copyOf(size)).isEmpty())
        }
        assertEquals(2, codec.parseConfigPayload(payload).size)
    }

    @Test fun `query sequences wrap unsigned and empty query emits nothing`() {
        val frames = BudsFrame.split(codec.getConfigs(254.toByte(), listOf(0x29, 0x66, 0x67)))
        assertEquals(listOf(254, 255, 0), frames.map { it.sequence.toInt() and 255 })
        assertEquals(0, codec.getConfigs(0, emptyList()).size)
    }

    @Test fun `clock command matches complete captured frame`() {
        assertArrayEquals(
            "fedcbac4f200081d0600286b0fd9f9ef".hexToBytes(),
            codec.setDeviceTime(0x1D, 1_796_200_953L),
        )
    }

    @Test fun `head tracking flag is inverted on the wire`() {
        // Owner-observed: 0 means tracking on, 1 means off (same convention as `02 06`).
        assertEquals("03006800", codec.setHeadTracking(0, true).let { BudsFrame.decode(it).payload.toHex() })
        assertEquals("03006801", codec.setHeadTracking(0, false).let { BudsFrame.decode(it).payload.toHex() })
        val on = codec.parseConfigPayload("03006800".hexToBytes()).filterIsInstance<ProtocolEvent.HeadTrackingChanged>()
        val off = codec.parseConfigPayload("03006801".hexToBytes()).filterIsInstance<ProtocolEvent.HeadTrackingChanged>()
        assertEquals(listOf(true), on.map { it.enabled })
        assertEquals(listOf(false), off.map { it.enabled })
    }

    @Test fun `confirmation reply has one byte while request has two`() {
        // Both directions use opcode 51, but their payloads differ (raw app-handshake capture).
        assertArrayEquals("fedcba04510003000101ef".hexToBytes(), codec.authConfirmAck(1))
        assertArrayEquals("fedcbac4510003010100ef".hexToBytes(), codec.authConfirmed(1))
    }
}
