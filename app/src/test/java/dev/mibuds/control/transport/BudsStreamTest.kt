package dev.mibuds.control.transport

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import org.junit.Assert.*
import org.junit.Test

class BudsStreamTest {
    @Test fun `EOF revokes the output before the owner can retry a write`() {
        val output = ByteArrayOutputStream()
        var closes = 0
        var notifications = 0
        lateinit var stream: BudsStream
        stream = BudsStream(ByteArrayInputStream(byteArrayOf()), output, { closes++ }) {
            notifications++
            stream.send(byteArrayOf(1))
        }
        stream.read { fail("No input expected") }
        stream.send(byteArrayOf(2))
        assertFalse(stream.isOpen)
        assertEquals(0, output.size())
        assertEquals(1, closes)
        assertEquals(1, notifications)
    }

    @Test fun `broken pipe closes once and repeated sends never reach the old stream`() {
        var writes = 0
        var closes = 0
        val errors = mutableListOf<Throwable?>()
        val output = object : OutputStream() {
            override fun write(value: Int) { writes++; throw IOException("Broken pipe") }
        }
        val stream = BudsStream(ByteArrayInputStream(byteArrayOf()), output, { closes++ }, errors::add)
        repeat(3) { stream.send(byteArrayOf(1)) }
        stream.read { fail("No input expected") }
        assertEquals(1, writes)
        assertEquals(1, closes)
        assertEquals(1, errors.size)
        assertEquals("Broken pipe", errors.single()?.message)
    }

    @Test fun `explicit close suppresses delayed EOF callbacks`() {
        var callbacks = 0
        var closes = 0
        val stream = BudsStream(ByteArrayInputStream(byteArrayOf()), ByteArrayOutputStream(), { closes++ }) { callbacks++ }
        stream.close()
        stream.close()
        stream.read { fail("Closed stream must not dispatch") }
        assertEquals(0, callbacks)
        assertEquals(1, closes)
    }

    @Test fun `new stream remains writable after old stream fails`() {
        val old = BudsStream(ByteArrayInputStream(byteArrayOf()), ByteArrayOutputStream(), {}, {})
        val output = ByteArrayOutputStream()
        val current = BudsStream(ByteArrayInputStream(byteArrayOf()), output, {}, {})
        old.read {}
        old.send(byteArrayOf(1))
        current.send(byteArrayOf(2))
        assertArrayEquals(byteArrayOf(2), output.toByteArray())
        assertTrue(current.isOpen)
    }

    @Test fun `received data is dispatched before the EOF callback`() {
        val events = mutableListOf<String>()
        val stream = BudsStream(ByteArrayInputStream(byteArrayOf(1, 2)), ByteArrayOutputStream(), {}) { events += "closed" }
        stream.read { events += it.joinToString() }
        assertEquals(listOf("1, 2", "closed"), events)
    }
}
