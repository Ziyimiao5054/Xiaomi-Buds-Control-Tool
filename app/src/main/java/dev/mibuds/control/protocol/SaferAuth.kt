package dev.mibuds.control.protocol

import java.security.SecureRandom

/**
 * SAFER+ (128-bit key, 8 rounds) challenge/response used by the serial channel.
 *
 * Implemented from the published SAFER+ algorithm description and checked against captured
 * challenge/response pairs from the device (`tools/btlog/captures`). The firmware does not use a
 * shared secret: the challenge itself seeds the key schedule, so the transform is public.
 *
 * Internally everything is held as `Int` in `0..255` and masked explicitly; that keeps the
 * byte-wise arithmetic of the cipher visible instead of relying on signed `Byte` overflow.
 */
class SaferAuth(private val random: SecureRandom = SecureRandom()) {

    private val tables: SaferTables by lazy { SaferTables() }

    fun newChallenge(): ByteArray = ByteArray(BLOCK_BYTES).also(random::nextBytes)

    fun computeChallengeResponse(challenge: ByteArray): ByteArray {
        require(challenge.size == BLOCK_BYTES) { "challenge must be $BLOCK_BYTES bytes" }
        val schedule = keySchedule(challenge)
        val response = encrypt(SEQUENCE_PLAINTEXT, schedule)
        return ByteArray(BLOCK_BYTES) { response[it].toByte() }
    }

    // ---- key schedule ----------------------------------------------------------------

    private fun keySchedule(seed: ByteArray): Array<IntArray> {
        val material = IntArray(BLOCK_BYTES) { seed[it].toInt() and 0xFF }
        material[BLOCK_BYTES - 1] = material[BLOCK_BYTES - 1] xor KEY_TAIL_MASK

        // Two sub-keys per round plus the final whitening key: 2 * 8 + 1 slots.
        val schedule = Array(2 * ROUND_COUNT + 1) { IntArray(BLOCK_BYTES) }
        material.copyInto(schedule[0])

        // The 17-byte shift register feeds on the key material plus its own xor checksum.
        val register = IntArray(BLOCK_BYTES + 1)
        material.copyInto(register, 0, 0, BLOCK_BYTES)
        var checksum = 0
        for (value in material) checksum = checksum xor value
        register[BLOCK_BYTES] = checksum

        for (round in 1..2 * ROUND_COUNT) {
            rotateRegister(register)
            val key = schedule[round]
            for (i in 0 until BLOCK_BYTES) {
                key[i] = (register[(round + i) % register.size] + tables.bias[round - 1][i]) and 0xFF
            }
        }
        return schedule
    }

    private fun rotateRegister(register: IntArray) {
        for (i in register.indices) {
            val value = register[i]
            register[i] = ((value ushr 5) or (value shl 3)) and 0xFF
        }
    }

    // ---- cipher ----------------------------------------------------------------------

    private fun encrypt(plaintext: IntArray, schedule: Array<IntArray>): IntArray {
        var block = plaintext.copyOf()

        for (round in 0 until ROUND_COUNT) {
            if (round == 2) mixWithPlaintext(block, plaintext)
            addRoundKey(block, schedule[round * 2])
            substitute(block)
            combineRoundKey(block, schedule[round * 2 + 1])
            linearLayer(block)
        }
        combineFinalKey(block, schedule[2 * ROUND_COUNT])
        return block
    }

    /** Round 2 folds the original input back in — a SAFER+ property, not a device quirk. */
    private fun mixWithPlaintext(block: IntArray, plaintext: IntArray) {
        for (i in 0 until BLOCK_BYTES) {
            block[i] = if (usesXor(i)) {
                block[i] xor plaintext[i]
            } else {
                (block[i] + plaintext[i]) and 0xFF
            }
        }
    }

    private fun addRoundKey(block: IntArray, key: IntArray) {
        for (i in 0 until BLOCK_BYTES) {
            block[i] = if (usesXor(i)) block[i] xor key[i] else (block[i] + key[i]) and 0xFF
        }
    }

    private fun substitute(block: IntArray) {
        for (i in 0 until BLOCK_BYTES) {
            block[i] = if (usesXor(i)) tables.exp[block[i]] else tables.log[block[i]]
        }
    }

    private fun combineRoundKey(block: IntArray, key: IntArray) {
        for (i in 0 until BLOCK_BYTES) {
            block[i] = if (usesXor(i)) (key[i] + block[i]) and 0xFF else key[i] xor block[i]
        }
    }

    private fun combineFinalKey(block: IntArray, key: IntArray) {
        for (i in 0 until BLOCK_BYTES) {
            block[i] = if (usesXor(i)) key[i] xor block[i] else (key[i] + block[i]) and 0xFF
        }
    }

    /**
     * SAFER+ linear layer. Each product is reduced modulo 256 before it is accumulated, which is
     * what the device does; accumulating wider values would produce a different response.
     */
    private fun linearLayer(block: IntArray) {
        val source = block.copyOf()
        for (row in 0 until BLOCK_BYTES) {
            var sum = 0
            for (column in 0 until BLOCK_BYTES) {
                sum += (LINEAR[row][column] * source[column]) and 0xFF
            }
            block[row] = sum and 0xFF
        }
    }

    private fun usesXor(lane: Int): Boolean = (1 shl lane) and XOR_LANES != 0

    /** Exp / log tables and the bias matrix, generated once. */
    private class SaferTables {
        val exp = IntArray(256) { index -> powerOf45(index) }
        val log = IntArray(256)
        val bias = Array(16) { row ->
            IntArray(16) { column ->
                val exponent = 17 * (row + 2) + (column + 1)
                val inner = mod257By45(exponent)
                val value = mod257By45Power(inner)
                if (value == 256) 0 else value
            }
        }

        init {
            // SAFER+ defines log(0) as 128 so the table stays indexable by any byte.
            log[0] = 128
            for (exponent in 0 until 256) {
                val value = mod257By45(exponent)
                if (value != 256) log[value] = exponent
            }
            exp[128] = 0
        }

        private fun powerOf45(exponent: Int): Int {
            val value = mod257By45(exponent)
            return if (value == 256) 0 else value
        }
    }

    private companion object {
        const val BLOCK_BYTES = 16
        const val ROUND_COUNT = 8
        const val KEY_TAIL_MASK = 6
        const val XOR_LANES = 0x9999
        const val MODULUS = 257
        const val GENERATOR = 45

        val SEQUENCE_PLAINTEXT = intArrayOf(
            0x11, 0x22, 0x33, 0x33, 0x22, 0x11, 0x11, 0x22,
            0x33, 0x33, 0x22, 0x11, 0x11, 0x22, 0x33, 0x33,
        )

        /** SAFER+ linear transform coefficients (powers of two), published with the algorithm. */
        val LINEAR = arrayOf(
            intArrayOf(2, 1, 1, 1, 4, 2, 1, 1, 2, 2, 4, 2, 4, 4, 16, 8),
            intArrayOf(2, 1, 1, 1, 4, 2, 1, 1, 1, 1, 2, 1, 2, 2, 8, 4),
            intArrayOf(1, 1, 4, 2, 2, 2, 4, 2, 16, 8, 4, 4, 2, 1, 1, 1),
            intArrayOf(1, 1, 4, 2, 1, 1, 2, 1, 8, 4, 2, 2, 2, 1, 1, 1),
            intArrayOf(16, 8, 2, 2, 4, 2, 4, 4, 1, 1, 4, 2, 1, 1, 2, 1),
            intArrayOf(8, 4, 1, 1, 2, 1, 2, 2, 1, 1, 4, 2, 1, 1, 2, 1),
            intArrayOf(2, 2, 4, 2, 4, 4, 16, 8, 2, 1, 1, 1, 4, 2, 1, 1),
            intArrayOf(1, 1, 2, 1, 2, 2, 8, 4, 2, 1, 1, 1, 4, 2, 1, 1),
            intArrayOf(4, 2, 4, 4, 16, 8, 2, 2, 1, 1, 2, 1, 1, 1, 4, 2),
            intArrayOf(2, 1, 2, 2, 8, 4, 1, 1, 1, 1, 2, 1, 1, 1, 4, 2),
            intArrayOf(4, 4, 16, 8, 1, 1, 2, 1, 4, 2, 1, 1, 4, 2, 2, 2),
            intArrayOf(2, 2, 8, 4, 1, 1, 2, 1, 4, 2, 1, 1, 2, 1, 1, 1),
            intArrayOf(1, 1, 2, 1, 1, 1, 4, 2, 4, 4, 16, 8, 2, 2, 4, 2),
            intArrayOf(1, 1, 2, 1, 1, 1, 4, 2, 2, 2, 8, 4, 1, 1, 2, 1),
            intArrayOf(4, 2, 1, 1, 2, 1, 1, 1, 4, 2, 2, 2, 16, 8, 4, 4),
            intArrayOf(4, 2, 1, 1, 2, 1, 1, 1, 2, 1, 1, 1, 8, 4, 2, 2),
        )

        fun mod257By45(exponent: Int): Int {
            var result = 1
            repeat(exponent) { result = (result * GENERATOR) % MODULUS }
            return result
        }

        fun mod257By45Power(exponent: Int): Int = mod257By45(exponent)
    }
}
