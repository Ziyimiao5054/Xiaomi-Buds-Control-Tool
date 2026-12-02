package dev.mibuds.control.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * `0x0C` has independent in-case and worn bits, so each ear has three states — the middle one,
 * "taken out but not worn", is what the mask value `!inCase && !worn` means.
 * Bit order is right-first (bit0 right in case, bit1 left in case), the label is left-first.
 */
class WearStateTest {

    private fun state(mask: Int) = WearState.fromMask(mask)

    @Test
    fun `both in case`() {
        val s = state(0x03)
        assertEquals(EarPlacement.IN_CASE, s.leftPlacement)
        assertEquals(EarPlacement.IN_CASE, s.rightPlacement)
        assertEquals("左在盒 · 右在盒", s.summary)
    }

    @Test
    fun `left taken out but not worn`() {
        // bit0 = right in case, bit1 = left in case (clear) → left is out of the case
        val s = state(0x01)
        assertEquals(EarPlacement.OFF_EAR, s.leftPlacement)
        assertEquals(EarPlacement.IN_CASE, s.rightPlacement)
        assertEquals("左摘下 · 右在盒", s.summary)
    }

    @Test
    fun `left worn while right still in case`() {
        // bit0 right in case + bit3 left worn
        val s = state(0x09)
        assertEquals(EarPlacement.WORN, s.leftPlacement)
        assertEquals("左佩戴 · 右在盒", s.summary)
    }

    @Test
    fun `both worn`() {
        val s = state(0x0C)
        assertEquals(EarPlacement.WORN, s.leftPlacement)
        assertEquals(EarPlacement.WORN, s.rightPlacement)
        assertEquals("左佩戴 · 右佩戴", s.summary)
    }

    @Test
    fun `both out of case and not worn`() {
        val s = state(0x00)
        assertEquals(EarPlacement.OFF_EAR, s.leftPlacement)
        assertEquals(EarPlacement.OFF_EAR, s.rightPlacement)
        assertEquals("左摘下 · 右摘下", s.summary)
    }

    @Test
    fun `lid closed is appended last`() {
        val s = state(0x13)
        assertEquals("左在盒 · 右在盒 · 盒盖关闭", s.summary)
    }

    @Test
    fun `in case wins over a stale worn bit`() {
        // Defensive: if the firmware ever sets both bits, "in case" is the safer reading.
        val s = state(0x03 or 0x08)
        assertEquals(EarPlacement.IN_CASE, s.leftPlacement)
    }
}
