package dev.mibuds.control.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Known-answer vectors for the SAFER+ challenge/response transform.
 *
 * The first four vectors are fixed answers of the published algorithm (128-bit key, 8 rounds);
 * the last two are real device handshakes captured from the REDMI Buds 8 Pro session. Together
 * they pin every arithmetic detail, including the byte truncation inside the linear layer.
 */class SaferAuthTest {

    private val auth = SaferAuth()

    @Test
    fun `matches reference vectors`() {
        val vectors = listOf(
            "000102030405060708090a0b0c0d0e0f" to "8713913c41434e091cad794a1b5d95c4",
            "ffffffffffffffffffffffffffffffff" to "f26249f9a7bc42731feb945fd9e8d06f",
            "11a1b2c3d4e5f60718293a4b5c6d7e8f" to "8909cd5ba83754455bba4d034a2bee5b",
            "deadbeefcafebabe0123456789abcdef" to "73df5267d07f701f90f4eae06810046e",
        )
        vectors.forEach { (challengeHex, expectedHex) ->
            val actual = auth.computeChallengeResponse(challengeHex.hexToBytes())
            assertArrayEquals(
                "challenge $challengeHex",
                expectedHex.hexToBytes(),
                actual,
            )
        }
    }

    @Test
    fun `matches hardware vectors from the redmi buds 8 pro capture`() {
        // reports/redmi-buds-8-pro-RE-report.md §5 — both directions of a real handshake.
        val vectors = listOf(
            "7351ff4aec29cdbaabf2fbe3467cc254" to "3b35cd9b76e7d6fb99a383dbf7917282",
            "fd2f4df189b784a04c0e74d62d6bc06a" to "bbb2fc32968de2d1c28df642f2d2bff2",
        )
        vectors.forEach { (challengeHex, expectedHex) ->
            assertArrayEquals(
                "hardware challenge $challengeHex",
                expectedHex.hexToBytes(),
                auth.computeChallengeResponse(challengeHex.hexToBytes()),
            )
        }
    }

    @Test
    fun `challenge is 16 bytes and random`() {
        val first = auth.newChallenge()
        val second = auth.newChallenge()
        assertEquals(16, first.size)
        assertTrue("two challenges should differ", !first.contentEquals(second))
    }

    @Test
    fun `handshake does not mutate the caller challenge`() {
        val challenge = "000102030405060708090a0b0c0d0e0f".hexToBytes()
        val copy = challenge.copyOf()
        auth.computeChallengeResponse(challenge)
        assertArrayEquals(copy, challenge)
    }
}
