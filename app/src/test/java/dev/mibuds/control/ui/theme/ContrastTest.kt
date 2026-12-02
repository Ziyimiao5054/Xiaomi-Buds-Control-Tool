package dev.mibuds.control.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The guard that keeps chip labels readable on both the primary hero and light cards. */
class ContrastTest {

    private val black = Color(0xFF1C1B1F)
    private val white = Color(0xFFFFFFFF)

    @Test
    fun `dark label on dark surface becomes white`() {
        val darkPrimary = Color(0xFF5F5F5F)
        assertEquals(white, black.readableOn(darkPrimary))
    }

    @Test
    fun `dark label on light surface is kept`() {
        val lightSurface = Color(0xFFF9F9F9)
        assertEquals(black, black.readableOn(lightSurface))
    }

    @Test
    fun `light label on dark surface is kept`() {
        val darkPrimary = Color(0xFF5F5F5F)
        assertEquals(white, white.readableOn(darkPrimary))
    }

    @Test
    fun `light label on light surface becomes dark`() {
        val lightSurface = Color(0xFFF9F9F9)
        assertEquals(black, white.readableOn(lightSurface))
    }

    @Test
    fun `brand purple keeps a white label`() {
        assertEquals(white, white.readableOn(Color(0xFF6750A4)))
    }

    @Test
    fun `dark surface detection`() {
        assertTrue(Color(0xFF5F5F5F).isDarkSurface())
        assertTrue(Color(0xFF6750A4).isDarkSurface())
        assertFalse(Color(0xFFEADDFF).isDarkSurface())
        assertFalse(Color(0xFFF9F9F9).isDarkSurface())
    }
}
