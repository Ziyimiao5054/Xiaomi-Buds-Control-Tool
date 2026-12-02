package dev.mibuds.control.protocol

/**
 * Frame layer for the earbud serial channel.
 *
 * Derived only from byte captures of the serial channel and the behaviour observed on the
 * device: a frame is
 * `FE DC BA | type | opcode | len(BE16) | [reserved] | seq | payload | EF`, where `len` counts
 * the payload plus one byte for request-shaped frames and plus two for replies.
 *
 * Implementation note: decoding walks a cursor over the buffer and reads the length field first,
 * so a decoded frame never consumes the frames that follow it in the same read.
 */
object BudsFrame {

    const val HEADER_0 = 0xFE
    const val HEADER_1 = 0xDC
    const val HEADER_2 = 0xBA
    const val TRAILER = 0xEF
    const val MAX_PAYLOAD = 1024

    private const val PREAMBLE = 3      // FE DC BA
    private const val FIXED_HEAD = 4    // type + opcode + two length bytes
    private const val SEQ_AND_TRAILER = 2

    fun encode(type: MessageType, opcode: Byte, sequence: Byte, payload: ByteArray): ByteArray {
        require(payload.size <= MAX_PAYLOAD) { "payload too large: ${payload.size}" }
        val reserved = if (type.isRequest) 0 else 1
        val lengthField = payload.size + 1 + reserved
        val frame = ByteArray(PREAMBLE + FIXED_HEAD + reserved + 1 + payload.size + 1)

        frame[0] = HEADER_0.toByte()
        frame[1] = HEADER_1.toByte()
        frame[2] = HEADER_2.toByte()
        frame[3] = type.code
        frame[4] = opcode
        frame[5] = (lengthField ushr 8).toByte()
        frame[6] = lengthField.toByte()

        var cursor = 7
        if (reserved == 1) frame[cursor++] = 0
        frame[cursor++] = sequence
        payload.copyInto(frame, cursor)
        frame[frame.lastIndex] = TRAILER.toByte()
        return frame
    }

    fun encode(type: MessageType, opcode: Opcode, sequence: Byte, payload: ByteArray): ByteArray =
        encode(type, opcode.code, sequence, payload)

    fun decode(buffer: ByteArray, offset: Int = 0): BudsMessage {
        val cursor = Cursor(buffer, offset)
        cursor.expectHeader()
        val type = MessageType.fromCode(cursor.byte())
            ?: fail("unknown message type", buffer, offset)
        val opcode = cursor.byte()
        val lengthField = cursor.u16()
        val reserved = if (type.isRequest) 0 else 1
        val payloadSize = lengthField - 1 - reserved
        require(payloadSize in 0..MAX_PAYLOAD) { "bad length $lengthField" }
        if (reserved == 1) {
            require(cursor.byte() == 0.toByte()) { "missing reserved byte" }
        }
        val sequence = cursor.byte()
        val payload = cursor.bytes(payloadSize)
        return BudsMessage(type, opcode, sequence, payload)
    }

    /** Size of the frame starting at [offset], or -1 when the header/length is not readable yet. */
    fun frameSizeAt(buffer: ByteArray, offset: Int): Int {
        if (buffer.size - offset < 7) return -1
        if (!hasHeaderAt(buffer, offset)) return -1
        val lengthField = ((buffer[offset + 5].toInt() and 0xFF) shl 8) or
            (buffer[offset + 6].toInt() and 0xFF)
        if (lengthField < 1 || lengthField > MAX_PAYLOAD) return -1
        return PREAMBLE + FIXED_HEAD + lengthField + 1
    }

    fun hasHeaderAt(buffer: ByteArray, offset: Int): Boolean =
        buffer.size - offset >= PREAMBLE &&
            buffer[offset] == HEADER_0.toByte() &&
            buffer[offset + 1] == HEADER_1.toByte() &&
            buffer[offset + 2] == HEADER_2.toByte()

    fun split(buffer: ByteArray): List<BudsMessage> {
        val frames = ArrayList<BudsMessage>(2)
        var offset = 0
        while (offset < buffer.size && hasHeaderAt(buffer, offset)) {
            val size = frameSizeAt(buffer, offset)
            if (size <= 0 || offset + size > buffer.size) break
            frames += decode(buffer, offset)
            offset += size
        }
        return frames
    }

    /** Streaming decoder: keeps a partial frame, drops noise, resynchronises on the next header. */
    class Accumulator {
        private var pending = ByteArray(0)

        fun feed(chunk: ByteArray): List<BudsMessage> {
            var data = pending + chunk
            val frames = ArrayList<BudsMessage>(2)
            while (true) {
                val start = data.indexOfHeader()
                if (start >= data.size) {
                    // No header in what we have: keep the last two bytes, they may be partial.
                    data = if (data.size >= 2) data.copyOfRange(data.size - 2, data.size) else data
                    break
                }
                if (start > 0) data = data.copyOfRange(start, data.size)

                val size = frameSizeAt(data, 0)
                if (size <= 0 || data.size < size) break

                // A frame can pass the header and length checks and still carry a type or payload
                // this firmware does not use (or the stream slipped out of sync). Dropping one byte
                // and rescanning keeps the rest of the stream alive instead of failing the session.
                val message = runCatching { decode(data, 0) }.getOrNull()
                if (message == null) {
                    data = data.copyOfRange(1, data.size)
                    continue
                }
                frames += message
                data = data.copyOfRange(size, data.size)
            }
            pending = data
            return frames
        }

        fun clear() {
            pending = ByteArray(0)
        }

        private fun ByteArray.indexOfHeader(): Int {
            for (i in 0..(size - 3)) {
                if (hasHeaderAt(this, i)) return i
            }
            return size
        }
    }

    private class Cursor(private val data: ByteArray, private var index: Int) {
        fun expectHeader() {
            require(hasHeaderAt(data, index)) { "missing frame header at $index" }
            index += PREAMBLE
        }

        fun byte(): Byte = data[index++]

        fun u16(): Int = ((byte().toInt() and 0xFF) shl 8) or (byte().toInt() and 0xFF)

        fun bytes(count: Int): ByteArray {
            require(index + count <= data.size) { "truncated frame" }
            return data.copyOfRange(index, index + count).also { index += count }
        }
    }

    private fun fail(reason: String, buffer: ByteArray, offset: Int): Nothing =
        throw IllegalArgumentException(
            "$reason 0x%02X at %d".format(buffer[offset + 3].toInt() and 0xFF, offset),
        )
}

fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xFF) }

fun String.hexToBytes(): ByteArray {
    val clean = filterNot { it.isWhitespace() }
    require(clean.length % 2 == 0) { "hex length must be even" }
    return ByteArray(clean.length / 2) { i ->
        clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
    }
}
