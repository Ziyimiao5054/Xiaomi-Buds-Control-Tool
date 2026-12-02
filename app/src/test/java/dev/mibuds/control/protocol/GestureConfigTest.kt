package dev.mibuds.control.protocol

import dev.mibuds.control.data.GestureType
import dev.mibuds.control.data.LongPressMask
import dev.mibuds.control.data.GestureAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Gesture records and writes, checked against the shape captured on device. */
class GestureConfigTest {

    private val codec = Buds8ProCodec()

    private fun payloadOf(frame: ByteArray): String = BudsFrame.decode(frame).payload.toHex()

    @Test
    fun `gesture write carries type and both sides`() {
        assertEquals(
            "050002010203",
            payloadOf(codec.writeGesture(0, GestureType.DOUBLE, 0x02, 0x03)),
        )
    }

    @Test
    fun `long press mask write is two bytes`() {
        // TLV length counts category + id + two mask bytes = 4.
        assertEquals("04000a0606", payloadOf(codec.writeLongPressMask(0, 0x06, 0x06)))
    }

    @Test
    fun `read record maps five triples`() {
        // type, left, right — order as stored on the firmware.
        val body = byteArrayOf(
            0x02,
            0x01, 0x02, 0x03, // 双击：上一首 / 下一首
            0x02, 0x08, 0x08, // 三击：无 / 无
            0x03, 0x06, 0x06, // 长按：噪声控制
            0x04, 0x01, 0x01, // 单击：播放/暂停
            0x05, 0x0B, 0x0B, // 滑动：音量加减
        )
        val bindings = codec.parseGestures(body)
        assertEquals(5, bindings.size)
        assertEquals(GestureType.DOUBLE, bindings[0].type)
        assertEquals(0x02, bindings[0].left)
        assertEquals(0x03, bindings[0].right)
        assertTrue(!bindings[0].isSymmetric)
        assertEquals(GestureAction.NOISE_CONTROL, bindings[2].leftAction)
        assertEquals(GestureAction.VOLUME_ROCKER, bindings[4].rightAction)
    }

    @Test
    fun `truncated gesture record is refused`() {
        assertTrue(codec.parseGestures(byteArrayOf(0x02, 0x01, 0x02)).isEmpty())
    }

    @Test
    fun `long press mask decodes both sides`() {
        assertEquals(0x06 to 0x03, codec.parseLongPressMask(byteArrayOf(0x0A, 0x06, 0x03)))
        assertNull(codec.parseLongPressMask(byteArrayOf(0x0A, 0x06)))
    }

    @Test
    fun `mask bits match the firmware order`() {
        assertEquals(0x07, LongPressMask.ALL)
        assertEquals(0x06, LongPressMask.toggle(LongPressMask.ALL, LongPressMask.OFF))
        assertTrue(LongPressMask.hasAnc(0x06) && !LongPressMask.hasOff(0x06))
    }
}
