package dev.mibuds.control.transport

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Bounded in-memory record of the control-channel traffic, so a user on another earbud model can
 * export what the app actually saw without enabling developer options or rooting the phone.
 *
 * Only the RFCOMM serial channel is recorded — enough to identify unknown message types and
 * configuration ids, which is what extends support to another model.
 */
object ChannelTrace {

    private const val MAX_LINES = 6000

    private val lines = ArrayDeque<String>()
    private val stamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Synchronized
    fun tx(bytes: ByteArray) = record("TX", bytes)

    @Synchronized
    fun rx(bytes: ByteArray) = record("RX", bytes)

    @Synchronized
    fun note(text: String) {
        push("## $text")
    }

    @Synchronized
    fun clear() = lines.clear()

    @Synchronized
    fun dump(): String = lines.joinToString("\n")

    @Synchronized
    fun size(): Int = lines.size

    private fun record(direction: String, bytes: ByteArray) {
        push("${stamp.format(Date())} $direction ${bytes.toHex()}")
    }

    private fun push(line: String) {
        if (lines.size >= MAX_LINES) lines.removeFirst()
        lines.addLast(line)
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}
