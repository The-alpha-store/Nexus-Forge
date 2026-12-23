package com.nexusforge.studio.ui.theme

import kotlin.math.pow

/** Design tokens as plain numbers (0xAARRGGBB) so contrast can be unit-tested without Android. */
enum class PaletteId(val key: String, val label: String) {
    CLAUDE("claude", "Paper"), STUDIO("studio", "Studio"), AURORA("aurora", "Aurora");

    companion object {
        fun parse(raw: String?): PaletteId = entries.firstOrNull { it.key == raw } ?: CLAUDE
    }
}

data class Tokens(
    val background: Long, val surface: Long, val elevated: Long, val outline: Long,
    val text: Long, val textMuted: Long, val accent: Long, val accentAlt: Long, val onAccent: Long
)

object DesignTokens {
    fun of(id: PaletteId, dark: Boolean): Tokens = when (id) {
        PaletteId.AURORA -> if (dark) Tokens(0xFF09090B, 0xFF16181D, 0xFF1C1F26, 0xFF26282F, 0xFFF4F4F5, 0xFFA1A1AA, 0xFFF97316, 0xFFFB923C, 0xFF09090B)
        else Tokens(0xFFFAFAFA, 0xFFFFFFFF, 0xFFF0F0F2, 0xFFE4E4E7, 0xFF18181B, 0xFF52525B, 0xFFC2410C, 0xFFEA580C, 0xFFFFFFFF)
        PaletteId.CLAUDE -> if (dark) Tokens(0xFF262624, 0xFF30302E, 0xFF3A3A37, 0xFF4A4945, 0xFFFAF9F5, 0xFFC2C0B6, 0xFFD97757, 0xFFE59B7E, 0xFF1F1E1D)
        else Tokens(0xFFFAF9F5, 0xFFFFFFFF, 0xFFF0EEE6, 0xFFDDD9CC, 0xFF141413, 0xFF5E5D59, 0xFFB5502F, 0xFFC96442, 0xFFFFFFFF)
        PaletteId.STUDIO -> if (dark) Tokens(0xFF131314, 0xFF1E1F20, 0xFF282A2C, 0xFF3C4043, 0xFFE3E3E3, 0xFFC4C7C5, 0xFFA8C7FA, 0xFF8AB4F8, 0xFF062E6F)
        else Tokens(0xFFFFFFFF, 0xFFF8F9FA, 0xFFF1F3F4, 0xFFDADCE0, 0xFF1F1F1F, 0xFF5F6368, 0xFF0B57D0, 0xFF1A73E8, 0xFFFFFFFF)
    }
}

object Greeting {
    fun forHour(hour: Int): String = when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Burning the midnight oil?"
    }
}
