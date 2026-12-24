package io.github.lespelos.punchtimer.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemePaletteTest {
    private val palettes = listOf("light" to LightPalette, "dark" to DarkPalette)

    @Test
    fun `light palette follows the issue table`() {
        with(LightPalette) {
            assertEquals(Color(0xFFFFFFFF), background)
            assertEquals(Color(0xFF1D1413), text)
            assertEquals(Color(0xFFF6E9E6), card)
            assertEquals(Color(0xFFC4241C), button)
            assertEquals(Color.White, onButton)
            assertEquals(Color(0xFF1D1413), selected)
            assertEquals(Color.White, onSelected)
            assertEquals(Color(0xFFA51C15), redText)
            assertEquals(Color(0xFF0F5A41), restMarker)
            assertEquals(Color(0xFF7A6460), outline)
            assertEquals(Color(0xFFE6D8D4), divider)
        }
    }

    @Test
    fun `dark palette follows the issue table`() {
        with(DarkPalette) {
            assertEquals(Color(0xFF1D1413), background)
            assertEquals(Color(0xFFF6E9E6), text)
            assertEquals(Color(0xFF2E2220), card)
            assertEquals(Color(0xFFC4241C), button)
            assertEquals(Color.White, onButton)
            assertEquals(Color(0xFFF6E9E6), selected)
            assertEquals(Color(0xFF1D1413), onSelected)
            assertEquals(Color(0xFFFFB4AB), redText)
            assertEquals(Color(0xFF2F9A74), restMarker)
            assertEquals(Color(0xFFA8928D), outline)
            assertEquals(Color(0xFF4A3C39), divider)
        }
    }

    @Test
    fun `main button is brand red with white content in both themes`() {
        assertEquals(PhaseWork, LightPalette.button)
        assertEquals(PhaseWork, DarkPalette.button)
        assertEquals(Color.White, LightPalette.onButton)
        assertEquals(Color.White, DarkPalette.onButton)
    }

    @Test
    fun `text pairs have at least 4_5 to 1 contrast in both themes`() {
        for ((name, p) in palettes) {
            val pairs =
                mapOf(
                    "text on background" to (p.text to p.background),
                    "text on card" to (p.text to p.card),
                    "button content" to (p.onButton to p.button),
                    "selected content" to (p.onSelected to p.selected),
                    "red text on background" to (p.redText to p.background),
                    "red text on card" to (p.redText to p.card),
                    "secondary text on background" to (p.outline to p.background),
                    "secondary text on card" to (p.outline to p.card),
                )
            for ((label, pair) in pairs) {
                val ratio = contrastRatio(pair.first, pair.second)
                assertTrue("$name $label = $ratio", ratio >= 4.5)
            }
        }
    }

    @Test
    fun `markers have at least 3 to 1 contrast on the background in both themes`() {
        for ((name, p) in palettes) {
            val markers = mapOf("rest marker" to p.restMarker, "main button" to p.button, "outline" to p.outline)
            for ((label, color) in markers) {
                val ratio = contrastRatio(color, p.background)
                assertTrue("$name $label = $ratio", ratio >= 3.0)
            }
        }
    }

    @Test
    fun `dark theme uses the lighter green only for markers`() {
        assertNotEquals(LightPalette.restMarker, DarkPalette.restMarker)
        assertEquals(Color(0xFF0F5A41), PhaseRest) // full-screen rest background is theme independent
    }

    @Test
    fun `schemes separate red text from the main button`() {
        for ((p, scheme) in listOf(LightPalette to lightScheme(), DarkPalette to darkScheme())) {
            assertEquals(p.redText, scheme.primary)
            assertEquals(p.button, scheme.primaryContainer)
            assertEquals(p.onButton, scheme.onPrimaryContainer)
            assertEquals(p.background, scheme.background)
            assertEquals(p.text, scheme.onBackground)
            assertEquals(p.card, scheme.surfaceContainerHigh)
            assertEquals(p.outline, scheme.outline)
            assertEquals(p.divider, scheme.outlineVariant)
        }
    }

    @Test
    fun `no surface falls back on a Material baseline tint`() {
        for (scheme in listOf(lightScheme(), darkScheme())) {
            val allowed = setOf(scheme.background, scheme.surfaceContainerHigh)
            val surfaces =
                listOf(
                    scheme.surface,
                    scheme.surfaceContainerLowest,
                    scheme.surfaceContainerLow,
                    scheme.surfaceContainer,
                    scheme.surfaceContainerHigh,
                    scheme.surfaceContainerHighest,
                    scheme.surfaceVariant,
                )
            assertTrue(surfaces.all { it in allowed })
        }
    }
}
