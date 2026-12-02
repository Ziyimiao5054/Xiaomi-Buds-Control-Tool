package dev.mibuds.control.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dynamic-colour wiring: the system scheme wins when it exists, otherwise the brand fallback
 * (Primary95 `#EADDFF`, the logo background) is used.
 */
class ThemeColorTest {

    private val dynamicSentinel = Color(0xFF00FF00)

    @Test
    fun `dynamic colour needs android 12`() {
        assertFalse(supportsDynamicColor(30))
        assertTrue(supportsDynamicColor(31))
        assertTrue(supportsDynamicColor(36))
    }

    @Test
    fun `system scheme wins when dynamic colour is available`() {
        val scheme = resolveColorScheme(
            darkTheme = false,
            dynamicColor = true,
            supportsDynamicColor = true,
            dynamicScheme = { FallbackLightScheme.copy(primary = dynamicSentinel) },
        )
        assertEquals(dynamicSentinel, scheme.primary)
    }

    @Test
    fun `fallback uses primary95 when no system colour is offered`() {
        val scheme = resolveColorScheme(
            darkTheme = false,
            dynamicColor = true,
            supportsDynamicColor = false,
            dynamicScheme = { error("must not be consulted without system colour") },
        )
        assertEquals(Primary95, scheme.primaryContainer)
        assertEquals(Color(0xFFEADDFF), scheme.primaryContainer)
        // Tone-40 primary keeps 4.5:1 text contrast on the light surface.
        assertEquals(Color(0xFF6750A4), scheme.primary)
    }

    @Test
    fun `dark fallback keeps primary95 as on-primary-container`() {
        val scheme = resolveColorScheme(
            darkTheme = true,
            dynamicColor = true,
            supportsDynamicColor = false,
            dynamicScheme = { error("must not be consulted without system colour") },
        )
        assertEquals(Primary95, scheme.onPrimaryContainer)
        assertEquals(Color(0xFFD0BCFF), scheme.primary)
    }

    @Test
    fun `dynamic colour can be disabled explicitly`() {
        val scheme = resolveColorScheme(
            darkTheme = false,
            dynamicColor = false,
            supportsDynamicColor = true,
            dynamicScheme = { error("dynamic colour is off") },
        )
        assertEquals(Primary95, scheme.primaryContainer)
    }
}
