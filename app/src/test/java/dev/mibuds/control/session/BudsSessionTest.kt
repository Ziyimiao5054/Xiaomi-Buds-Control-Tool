package dev.mibuds.control.session

import dev.mibuds.control.data.AncLevels
import dev.mibuds.control.data.AncMode
import dev.mibuds.control.data.ConnectionPhase
import dev.mibuds.control.data.Scene
import dev.mibuds.control.protocol.BudsFrame
import dev.mibuds.control.protocol.BudsMessage
import dev.mibuds.control.protocol.MessageType
import dev.mibuds.control.protocol.Opcode
import dev.mibuds.control.protocol.hexToBytes
import dev.mibuds.control.protocol.toHex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * End-to-end protocol test with a fake REDMI Buds 8 Pro: the test plays the earbud side and
 * asserts both the frames the phone emits and the state it ends up in.
 */
class BudsSessionTest {

    private val sent = mutableListOf<ByteArray>()
    private val session = BudsSession().apply { attach { sent += it } }

    private fun emitted(): List<BudsMessage> = sent.flatMap { BudsFrame.split(it) }

    private fun lastMessage(): BudsMessage = emitted().last()

    private fun connect() {
        session.onConnected("REDMI Buds 8 Pro", "24:B2:31:DD:C0:EE")
        // Earbud answers our challenge, then asks for confirmation.
        session.handle(BudsMessage(MessageType.RESPONSE, Opcode.AUTH_CHALLENGE.code, 0x00, byteArrayOf(0x01)))
        session.handle(BudsMessage(MessageType.EARBUDS_REQUEST, Opcode.AUTH_CONFIRM.code, 0x01, byteArrayOf(0x01)))
    }

    @Test
    fun `ambient controls stay disabled until a real mode arrives`() {
        connect()
        // 走完握手：设备信息应答之后才算 Ready
        session.handle(BudsMessage(MessageType.RESPONSE, Opcode.GET_DEVICE_INFO.code, 0x00, ByteArray(0)))
        // 刚连上：还没读到模式，界面不该高亮任何档位
        assertTrue(!session.state.value.ancStateKnown)
        assertTrue(!session.state.value.ambientControlsEnabled)

        // 耳机回读 0x0B = 降噪
        session.handle(BudsMessage(MessageType.RESPONSE, Opcode.GET_CONFIG.code, 0x01, "04000b010a".hexToBytes()))
        assertTrue(session.state.value.ancStateKnown)
        assertTrue(session.state.value.ambientControlsEnabled)
        assertEquals(AncMode.NOISE_CANCELLING, session.state.value.ancMode)
    }

    @Test
    fun `both earbuds in case disables the ambient card`() {
        connect()
        session.handle(BudsMessage(MessageType.RESPONSE, Opcode.GET_DEVICE_INFO.code, 0x00, ByteArray(0)))
        session.handle(BudsMessage(MessageType.RESPONSE, Opcode.GET_CONFIG.code, 0x01, "04000b010a".hexToBytes()))
        assertTrue(session.state.value.ambientControlsEnabled)

        // 佩戴状态：两只都在盒（bit0 右、bit1 左，两个都置位）
        session.handle(BudsMessage(MessageType.EARBUDS_NOTIFY, Opcode.NOTIFY_CONFIG.code, 0x02, "0300 0c 03".replace(" ","").hexToBytes()))
        assertTrue(session.state.value.bothBudsInCase)
        assertTrue(!session.state.value.ambientControlsEnabled)

        // 取出并戴上右耳（bit2）才恢复
        session.handle(BudsMessage(MessageType.EARBUDS_NOTIFY, Opcode.NOTIFY_CONFIG.code, 0x03, "03000c04".hexToBytes()))
        assertTrue(!session.state.value.bothBudsInCase)
        assertTrue(session.state.value.ambientControlsEnabled)
    }

    @Test
    fun `both earbuds off the ear disables the ambient card`() {
        connect()
        session.handle(BudsMessage(MessageType.RESPONSE, Opcode.GET_DEVICE_INFO.code, 0x00, ByteArray(0)))
        session.handle(BudsMessage(MessageType.RESPONSE, Opcode.GET_CONFIG.code, 0x01, "04000b010a".hexToBytes()))
        assertTrue(session.state.value.ambientControlsEnabled)

        // 佩戴掩码 0：两只都不在盒、都不在耳（摘下）
        session.handle(BudsMessage(MessageType.EARBUDS_NOTIFY, Opcode.NOTIFY_CONFIG.code, 0x02, "03000c00".hexToBytes()))
        assertTrue(session.state.value.bothBudsOffEar)
        assertTrue(!session.state.value.ambientControlsEnabled)

        // 戴回右耳（bit2）即可恢复
        session.handle(BudsMessage(MessageType.EARBUDS_NOTIFY, Opcode.NOTIFY_CONFIG.code, 0x03, "03000c04".hexToBytes()))
        assertTrue(session.state.value.anyBudWorn)
        assertTrue(session.state.value.ambientControlsEnabled)
    }

    @Test
    fun `multipoint switch updates immediately and reads back`() {
        connect()
        session.handle(BudsMessage(MessageType.RESPONSE, Opcode.GET_DEVICE_INFO.code, 0x00, ByteArray(0)))
        session.handle(BudsMessage(MessageType.RESPONSE, Opcode.GET_CONFIG.code, 0x01, "03000400".hexToBytes()))
        assertEquals(false, session.state.value.multipoint)

        session.setMultipoint(true)
        assertEquals(true, session.state.value.multipoint)

        val opcodes = emitted().map { it.opcode }
        assertTrue(opcodes.contains(Opcode.SET_CONFIG))
        assertEquals(Opcode.GET_CONFIG, emitted().last().opcode)

        // 耳机回读确认
        session.handle(BudsMessage(MessageType.RESPONSE, Opcode.GET_CONFIG.code, 0x02, "03000401".hexToBytes()))
        assertEquals(true, session.state.value.multipoint)
    }

    @Test
    fun `unknown opcode stays out of the interface text`() {
        connect()
        session.handle(BudsMessage(MessageType.EARBUDS_NOTIFY, 0x87.toByte(), 0x01, byteArrayOf(0x01, 0x02)))
        val event = session.state.value.lastEvent.orEmpty()
        assertTrue("界面文案不应包含十六进制：$event", !event.contains("0x") && !event.contains("01 02"))
        assertTrue(event.isNotEmpty())
    }

    @Test
    fun `disconnect clears volatile device data`() {
        connect()
        session.handle(BudsMessage(MessageType.EARBUDS_NOTIFY, Opcode.REPORT_STATUS.code, 0x01, "0400020304".hexToBytes()))
        assertTrue(session.state.value.batteries.isNotEmpty())

        session.onDisconnected(null)
        assertTrue(session.state.value.batteries.isEmpty())
        assertNull(session.state.value.wear)
    }

    @Test
    fun `mode switch shows up before the earbuds answer`() {
        connect()
        session.setAncMode(AncMode.NOISE_CANCELLING)
        // 立刻可见：磁贴与卡片不等设备回报
        assertEquals(AncMode.NOISE_CANCELLING, session.state.value.ancMode)
        // 同时发出了写入与一次回读
        val opcodes = emitted().map { it.opcode }
        assertEquals(Opcode.ANC, opcodes.last { it != Opcode.GET_CONFIG })
        assertEquals(Opcode.GET_CONFIG, emitted().last().opcode)
    }

    @Test
    fun `stale mode report does not flip the pending choice`() {
        connect()
        session.handle(BudsMessage(MessageType.EARBUDS_NOTIFY, Opcode.REPORT_STATUS.code, 0x01, "02040000".hexToBytes()))
        assertEquals(AncMode.OFF, session.state.value.ancMode)

        session.setAncMode(AncMode.NOISE_CANCELLING)
        // 写入尚未生效，耳机先回推旧的「关闭」
        session.handle(BudsMessage(MessageType.EARBUDS_NOTIFY, Opcode.REPORT_STATUS.code, 0x02, "02040000".hexToBytes()))
        assertEquals(AncMode.NOISE_CANCELLING, session.state.value.ancMode)

        // 耳机确认后保持
        session.handle(BudsMessage(MessageType.EARBUDS_NOTIFY, Opcode.REPORT_STATUS.code, 0x03, "0204010a".hexToBytes()))
        assertEquals(AncMode.NOISE_CANCELLING, session.state.value.ancMode)
    }

    @Test
    fun `handshake acknowledges and initialises`() {
        session.onConnected("REDMI Buds 8 Pro", "24:B2:31:DD:C0:EE")
        assertEquals(1, sent.size)
        val challenge = lastMessage()
        assertEquals(Opcode.AUTH_CHALLENGE, challenge.opcode)
        assertEquals(17, challenge.payload.size)

        session.handle(BudsMessage(MessageType.RESPONSE, Opcode.AUTH_CHALLENGE.code, 0x00, byteArrayOf(0x01)))
        assertEquals(Opcode.AUTH_CONFIRM, lastMessage().opcode)

        val before = emitted().size
        session.handle(
            BudsMessage(MessageType.EARBUDS_REQUEST, Opcode.AUTH_CONFIRM.code, 0x01, byteArrayOf(0x01)),
        )
        val frames = emitted().drop(before)
        assertEquals(Opcode.AUTH_CONFIRM, frames[0].opcode)
        assertEquals(MessageType.RESPONSE, frames[0].type)
        // The stock app stamps the earbud clock once per connection, before the queries.
        assertEquals(Opcode.SET_CONFIG, frames[1].opcode)
        assertEquals(0x28, frames[1].payload[2].toInt() and 0xFF)
        assertEquals(Opcode.GET_DEVICE_INFO, frames[2].opcode)
        assertEquals(Opcode.GET_DEVICE_RUN_INFO, frames[3].opcode)

        val configs = frames.drop(4)
        assertEquals(16, configs.size)
        assertTrue(configs.all { it.opcode == Opcode.GET_CONFIG })
        assertEquals(
            listOf(0x02, 0x04, 0x07, 0x0A, 0x0B, 0x0C, 0x1E, 0x24, 0x29, 0x36, 0x37, 0x47, 0x5D, 0x66, 0x67, 0x68),
            configs.map { it.payload[1].toInt() and 0xFF },
        )
        assertEquals("0002", configs[0].payload.toHex())
    }

    @Test
    fun `device info makes the session ready`() {
        connect()
        val ascii = "vela os earbuds".toByteArray(Charsets.US_ASCII)
        val payload = byteArrayOf((ascii.size + 1).toByte(), 0x00) + ascii
        session.handle(BudsMessage(MessageType.RESPONSE, Opcode.GET_DEVICE_INFO.code, 0x02, payload))

        assertEquals(ConnectionPhase.Ready, session.state.value.connection)
        assertEquals("vela os earbuds", session.state.value.productString)
    }

    @Test
    fun `every notification is acknowledged`() {
        connect()

        val before = emitted().size
        session.handle(
            BudsMessage(
                MessageType.EARBUDS_NOTIFY, Opcode.NOTIFY_CONFIG.code, 0x10,
                "03006601".hexToBytes(),
            ),
        )
        assertEquals(true, session.state.value.smartAnc)
        var ack = emitted().drop(before).single()
        assertEquals(Opcode.NOTIFY_CONFIG, ack.opcode)
        assertEquals(MessageType.RESPONSE, ack.type)
        assertEquals(0x10.toByte(), ack.sequence)

        val beforeBattery = emitted().size
        session.handle(
            BudsMessage(
                MessageType.EARBUDS_NOTIFY, Opcode.REPORT_STATUS.code, 0x11,
                "040064e455".hexToBytes(),
            ),
        )
        assertEquals(100, session.state.value.leftBattery?.level)
        ack = emitted().drop(beforeBattery).single()
        assertEquals(Opcode.REPORT_STATUS, ack.opcode)

        val beforeEvent = emitted().size
        session.handle(
            BudsMessage(
                MessageType.EARBUDS_NOTIFY, Opcode.EARBUDS_EVENT_07.code, 0x12,
                byteArrayOf(0x00),
            ),
        )
        ack = emitted().drop(beforeEvent).single()
        assertEquals(Opcode.EARBUDS_EVENT_07, ack.opcode)
        assertEquals(0, ack.payload.size)
    }

    @Test
    fun `anc level is only trusted in anc mode`() {
        connect()
        // mode 0 (off) with a stale level of 10 must not overwrite the stored depth.
        session.handle(
            BudsMessage(
                MessageType.EARBUDS_NOTIFY, Opcode.NOTIFY_CONFIG.code, 0x20,
                "04000b000a".hexToBytes(),
            ),
        )
        assertEquals(AncMode.OFF, session.state.value.ancMode)
        assertEquals(AncLevels.BALANCED, session.state.value.ancLevel)
        assertEquals(false, session.state.value.ancLevelKnown)

        // mode 1 with level 19 is authoritative.
        session.handle(
            BudsMessage(
                MessageType.EARBUDS_NOTIFY, Opcode.NOTIFY_CONFIG.code, 0x21,
                "04000b0113".hexToBytes(),
            ),
        )
        assertEquals(AncMode.NOISE_CANCELLING, session.state.value.ancMode)
        assertEquals(AncLevels.DEEP, session.state.value.ancLevel)
        assertEquals(true, session.state.value.ancLevelKnown)
    }

    @Test
    fun `smart anc locks the manual depth locally`() {
        connect()
        session.handle(
            BudsMessage(
                MessageType.EARBUDS_NOTIFY, Opcode.NOTIFY_CONFIG.code, 0x22,
                "03006601".hexToBytes(),
            ),
        )
        val before = emitted().size
        session.setAncLevel(5)

        assertEquals(before, emitted().size)
        assertNotNull(session.state.value.lastError)
        assertTrue(session.state.value.lastError!!.contains("锁定"))
    }

    @Test
    fun `active scene refuses manual mode changes and reports the forced off`() {
        connect()
        // Scene on.
        session.handle(
            BudsMessage(
                MessageType.EARBUDS_NOTIFY, Opcode.NOTIFY_CONFIG.code, 0x23,
                "03006702".hexToBytes(),
            ),
        )
        assertEquals(Scene.TRANSIT, session.state.value.scene)

        // A second scene notification carrying ANC off is what the earbuds send.
        session.handle(
            BudsMessage(
                MessageType.EARBUDS_NOTIFY, Opcode.NOTIFY_CONFIG.code, 0x24,
                "04000b0000".hexToBytes(),
            ),
        )
        assertTrue(session.state.value.lastEvent!!.contains("场景"))

        val before = emitted().size
        session.setAncMode(AncMode.NOISE_CANCELLING)
        assertEquals(before, emitted().size)
        assertTrue(session.state.value.lastError!!.contains("场景"))
    }

    @Test
    fun `wear mask updates the wear state`() {
        connect()
        session.handle(
            BudsMessage(
                MessageType.EARBUDS_NOTIFY, Opcode.NOTIFY_CONFIG.code, 0x25,
                "03000c13".hexToBytes(),
            ),
        )
        val wear = session.state.value.wear
        assertNotNull(wear)
        assertEquals(true, wear!!.lidClosed)
        assertEquals(false, wear.leftWorn)
    }

    @Test
    fun `battery merge keeps previously known slots`() {
        connect()
        session.handle(statusFrame("040064e455"))
        // 0xFF means "unknown" for the left slot, so the previous 100 % must survive.
        session.handle(statusFrame("0400ff6455"))

        val state = session.state.value
        assertEquals(100, state.leftBattery?.level)
        assertEquals(100, state.rightBattery?.level)
        assertEquals(85, state.caseBattery?.level)
    }

    private fun statusFrame(hex: String): BudsMessage = BudsMessage(
        MessageType.EARBUDS_NOTIFY,
        Opcode.REPORT_STATUS.code,
        0x30,
        hex.filterNot { it == ' ' }.hexToBytes(),
    )

    @Test
    fun `adaptive sound flips immediately and asks for a read-back`() {
        connect()
        val before = emitted().size
        session.setAdaptiveSound(true)

        assertEquals(true, session.state.value.adaptiveSound)
        val frames = emitted().drop(before)
        assertEquals(2, frames.size)
        assertEquals(Opcode.SET_CONFIG, frames[0].opcode)
        assertEquals("03002901", frames[0].payload.toHex())
        assertEquals(Opcode.GET_CONFIG, frames[1].opcode)
        assertEquals("0029", frames[1].payload.toHex())
    }

    @Test
    fun `read-back corrects an optimistic switch value`() {
        connect()
        session.setAdaptiveSound(true)
        // Firmware reports it stayed off: the device wins over the optimistic tap.
        session.handle(
            BudsMessage(MessageType.RESPONSE, Opcode.GET_CONFIG.code, 0x33, "03002900".hexToBytes()),
        )
        assertEquals(false, session.state.value.adaptiveSound)
    }

    @Test
    fun `smart anc and scene also read back`() {
        connect()
        var before = emitted().size
        session.setSmartAnc(true)
        assertEquals(true, session.state.value.smartAnc)
        assertEquals("0066", emitted().drop(before)[1].payload.toHex())

        before = emitted().size
        session.setScene(Scene.TRANSIT)
        assertEquals(Scene.TRANSIT, session.state.value.scene)
        assertEquals("0067", emitted().drop(before)[1].payload.toHex())
    }

    @Test
    fun `disconnect surfaces the failure reason`() {
        connect()
        session.onDisconnected("socket closed by peer")
        assertEquals(ConnectionPhase.Failed, session.state.value.connection)
        assertNotNull(session.state.value.lastError)
    }

    @Test
    fun `audio mode retries when the read-back disagrees`() {
        connect()
        session.setAudioMode(dev.mibuds.control.data.AudioMode.DOLBY)
        assertEquals(dev.mibuds.control.data.AudioMode.DOLBY, session.state.value.audioMode)

        // Firmware answers the read-back with the old value: ask again with the same write.
        val before = emitted().size
        session.handle(BudsMessage(MessageType.RESPONSE, Opcode.GET_CONFIG.code, 0x40, "03001e0b".hexToBytes()))
        val retry = emitted().drop(before)
        assertEquals(2, retry.size)
        assertEquals(Opcode.SET_CONFIG, retry[0].opcode)
        assertEquals("03001d03", retry[0].payload.toHex())

        // Second read-back confirms, so nothing else is sent.
        val settled = emitted().size
        session.handle(BudsMessage(MessageType.RESPONSE, Opcode.GET_CONFIG.code, 0x42, "03001e03".hexToBytes()))
        assertEquals(settled, emitted().size)
        assertEquals(dev.mibuds.control.data.AudioMode.DOLBY, session.state.value.audioMode)
        assertNull(session.state.value.lastError)
    }

    @Test
    fun `audio mode surfaces an error when retries run out`() {
        connect()
        session.setAudioMode(dev.mibuds.control.data.AudioMode.XIAOMI)
        repeat(3) { index ->
            session.handle(
                BudsMessage(MessageType.RESPONSE, Opcode.GET_CONFIG.code, (0x50 + index).toByte(), "03001e03".hexToBytes()),
            )
        }
        val state = session.state.value
        assertEquals(dev.mibuds.control.data.AudioMode.DOLBY, state.audioMode)
        assertNotNull(state.lastError)
    }

    @Test
    fun `head tracking is refused unless xiaomi spatial audio is active`() {
        connect()
        session.handle(BudsMessage(MessageType.RESPONSE, Opcode.GET_CONFIG.code, 0x30, "03001e03".hexToBytes()))
        assertEquals(dev.mibuds.control.data.AudioMode.DOLBY, session.state.value.audioMode)

        val before = emitted().size
        session.setHeadTracking(true)
        assertEquals(before, emitted().size)
        assertNotNull(session.state.value.lastError)
        assertEquals(false, session.state.value.headTracking == true)
    }

    @Test
    fun `leaving xiaomi spatial audio turns head tracking off`() {
        connect()
        session.handle(BudsMessage(MessageType.RESPONSE, Opcode.GET_CONFIG.code, 0x30, "03001e0b".hexToBytes()))
        session.setHeadTracking(true)
        assertEquals(true, session.state.value.headTracking)

        val before = emitted().size
        session.setAudioMode(dev.mibuds.control.data.AudioMode.DOLBY)
        val frames = emitted().drop(before)
        assertEquals(false, session.state.value.headTracking)
        assertTrue(frames.any { it.opcode == Opcode.SET_CONFIG && it.payload.toHex() == "03006801" })
    }

    @Test
    fun `preset write is retried until the read-back agrees`() {
        connect()
        session.setSoundPreset(dev.mibuds.control.data.SoundPreset.BASS)
        val first = emitted().filter { it.opcode == Opcode.SET_CONFIG }.map { it.payload.toHex() }
        assertTrue(first.contains("03000705"))

        val before = emitted().size
        session.handle(BudsMessage(MessageType.RESPONSE, Opcode.GET_CONFIG.code, 0x60, "03000701".hexToBytes()))
        val retry = emitted().drop(before)
        assertTrue(retry.any { it.opcode == Opcode.SET_CONFIG && it.payload.toHex() == "03000705" })

        session.handle(BudsMessage(MessageType.RESPONSE, Opcode.GET_CONFIG.code, 0x62, "03000705".hexToBytes()))
        assertEquals(dev.mibuds.control.data.SoundPreset.BASS, session.state.value.soundPreset)
        assertNull(session.state.value.lastError)
    }

    @Test
    fun `transparency reacts immediately and confirms from the device report`() {
        connect()
        session.setTransparencyLevel(dev.mibuds.control.data.TransparencyLevel.VOICE)
        // Optimistic: the pill moves before the earbuds answer.
        assertEquals(dev.mibuds.control.data.TransparencyLevel.VOICE, session.state.value.transparencyLevel)

        session.handle(
            BudsMessage(MessageType.RESPONSE, Opcode.GET_CONFIG.code, 0x70, "04000b0201".hexToBytes()),
        )
        assertEquals(dev.mibuds.control.data.TransparencyLevel.VOICE, session.state.value.transparencyLevel)
        assertNull(session.state.value.lastError)
    }

    @Test
    fun `repeated transparency taps on the same target send one frame`() {
        connect()
        repeat(4) { session.setTransparencyLevel(dev.mibuds.control.data.TransparencyLevel.AMBIENT) }
        val writes = emitted().filter {
            it.opcode == Opcode.SET_CONFIG && it.payload.toHex() == "04000b0202"
        }
        assertEquals(1, writes.size)
    }

    @Test
    fun `transparency falls back when the earbuds never answer`() {
        val scoped = BudsSession(scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default))
        val frames = mutableListOf<ByteArray>()
        scoped.attach { frames += it }
        scoped.handle(BudsMessage(MessageType.EARBUDS_REQUEST, Opcode.AUTH_CONFIRM.code, 0x01, byteArrayOf(0x01)))
        scoped.handle(BudsMessage(MessageType.RESPONSE, Opcode.GET_DEVICE_INFO.code, 0x02, byteArrayOf(0x0B, 0x00) + "vela os earbuds".toByteArray()))

        scoped.setTransparencyLevel(dev.mibuds.control.data.TransparencyLevel.VOICE)
        assertEquals(dev.mibuds.control.data.TransparencyLevel.VOICE, scoped.state.value.transparencyLevel)

        Thread.sleep(1_600)
        assertNull(scoped.state.value.transparencyLevel)
        assertNotNull(scoped.state.value.lastError)
    }

    @Test
    fun `switching to another earbud replaces the displayed name`() {
        connect()
        session.onConnected("REDMI Buds 8 Pro", "24:B2:31:DD:C0:EE")
        assertEquals("REDMI Buds 8 Pro", session.state.value.deviceName)

        // A different device: the old label must not survive, even if the stack reports no name.
        session.onConnected(null, "AA:BB:CC:DD:EE:FF")
        assertEquals("AA:BB:CC:DD:EE:FF", session.state.value.deviceName)
        assertEquals("AA:BB:CC:DD:EE:FF", session.state.value.address)

        // Reconnecting the same device keeps the label that is already known.
        session.onConnected("Redmi Buds 6", "AA:BB:CC:DD:EE:FF")
        session.onConnected(null, "AA:BB:CC:DD:EE:FF")
        assertEquals("Redmi Buds 6", session.state.value.deviceName)
    }

    @Test
    fun `reconnect keeps known state while handshaking`() {
        connect()
        session.handle(
            BudsMessage(
                MessageType.EARBUDS_NOTIFY, Opcode.NOTIFY_CONFIG.code, 0x26,
                "03006601".hexToBytes(),
            ),
        )
        assertEquals(true, session.state.value.smartAnc)

        session.onConnected("REDMI Buds 8 Pro", "24:B2:31:DD:C0:EE")
        val reopened = session.state.value
        // A short channel drop must not blank the screen: values survive until fresh read-backs
        // replace them, so user actions are not swallowed by a re-handshake.
        assertEquals(ConnectionPhase.Handshaking, reopened.connection)
        assertEquals(true, reopened.smartAnc)
        assertEquals("REDMI Buds 8 Pro", reopened.deviceName)
    }
}
