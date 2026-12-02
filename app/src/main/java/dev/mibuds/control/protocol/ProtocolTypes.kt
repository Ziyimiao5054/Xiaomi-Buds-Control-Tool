package dev.mibuds.control.protocol

/**
 * Wire vocabulary of the earbud serial channel: direction byte, command byte and the decoded
 * message holder. Values come from captured traffic; unknown bytes are preserved so firmware
 * additions are not silently dropped.
 */
enum class MessageType(val code: Byte) {
    PHONE_REQUEST(0xC4.toByte()),
    RESPONSE(0x04),
    EARBUDS_REQUEST(0xC0.toByte()),
    EARBUDS_NOTIFY(0xC7.toByte()),
    ;

    /** Bit 6 marks request-shaped frames; only replies carry the extra reserved byte. */
    val isRequest: Boolean get() = (code.toInt() and 0x40) != 0

    companion object {
        fun fromCode(code: Byte): MessageType? = entries.firstOrNull { it.code == code }
    }
}

enum class Opcode(val code: Byte) {
    GET_DEVICE_INFO(0x02),
    EARBUDS_EVENT_07(0x07),
    ANC(0x08),
    GET_DEVICE_RUN_INFO(0x09),
    REPORT_STATUS(0x0E),
    AUTH_CHALLENGE(0x50),
    AUTH_CONFIRM(0x51),
    SET_CONFIG(0xF2.toByte()),
    GET_CONFIG(0xF3.toByte()),
    NOTIFY_CONFIG(0xF4.toByte()),
    ;

    companion object {
        fun fromCode(code: Byte): Opcode? = entries.firstOrNull { it.code == code }
    }
}

class BudsMessage(
    val type: MessageType,
    val opcodeCode: Byte,
    val sequence: Byte,
    val payload: ByteArray,
) {
    val opcode: Opcode? get() = Opcode.fromCode(opcodeCode)

    override fun toString(): String =
        "BudsMessage(type=$type, opcode=0x%02X, seq=%d, payload=%s)"
            .format(opcodeCode.toInt() and 0xFF, sequence.toInt() and 0xFF, payload.toHex())
}
