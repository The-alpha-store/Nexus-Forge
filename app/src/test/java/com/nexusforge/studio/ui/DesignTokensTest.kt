package com.nexusforge.studio.ui

import com.nexusforge.studio.ui.theme.*
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class DesignTokensTest {
    private fun lum(c: Long): Double {
        fun ch(shift: Int): Double {
            val v = ((c shr shift) and 0xFF) / 255.0
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * ch(16) + 0.7152 * ch(8) + 0.0722 * ch(0)
    }
    private fun contrast(a: Long, b: Long) = (maxOf(lum(a), lum(b)) + 0.05) / (minOf(lum(a), lum(b)) + 0.05)

    @Test fun everyPaletteIsReadableInBothModes() {
        for (id in PaletteId.entries) for (dark in listOf(true, false)) {
            val t = DesignTokens.of(id, dark)
            for (bg in listOf(t.background, t.surface, t.elevated)) {
                assertTrue("$id $dark text", contrast(t.text, bg) >= 7.0)
                assertTrue("$id $dark muted", contrast(t.textMuted, bg) >= 4.5)
            }
            assertTrue("$id $dark accent", contrast(t.accent, t.surface) >= 3.0)
            assertTrue("$id $dark onAccent", contrast(t.onAccent, t.accent) >= 4.5)
        }
    }
}
