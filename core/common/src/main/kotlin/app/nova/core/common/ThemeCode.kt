package app.nova.core.common

/**
 * A theme as a short text that can be copied between phones. A background of -1 means default.
 * [style]: 0 neumorphic, 1 glass, 2 flat, 3 soft 3D, 4 skeuomorphic, 5 liquid glass, 6 aurora, 7 cyberpunk,
 * 8 fluent, 9 material 3, 10 minimal outline, 11 3D premium, 12 soft UI, 13 hybrid neo-glass.
 * [secondary] is -1 when unset. [shadow] and [highlight] are percentages (100 = normal).
 * [gradient] is a second background colour, -1 for none.
 */
data class ThemeSpec(
    val accent: Int,
    val background: Int,
    val depth: Int,
    val corner: Int,
    val style: Int = 0,
    val secondary: Int = -1,
    val shadow: Int = 100,
    val highlight: Int = 100,
    val gradient: Int = -1,
) {
    private val extended get() = secondary >= 0 || shadow != 100 || highlight != 100 || gradient >= 0

    fun encode(): String {
        val back = if (background < 0) "-" else ColorMath.toHex(background)
        val base = "${ColorMath.toHex(accent)};$back;$depth;$corner"
        if (extended) {
            val sec = if (secondary < 0) "-" else ColorMath.toHex(secondary)
            val grad = if (gradient < 0) "-" else ColorMath.toHex(gradient)
            return "FELLAS3;$base;$style;$sec;$shadow;$highlight;$grad"
        }
        // The original formats are kept so older codes and phones still match.
        return if (style == 0) "FELLAS1;$base" else "FELLAS2;$base;$style"
    }

    companion object {
        const val MAX_STYLE = 13

        fun decode(text: String): ThemeSpec? {
            val parts = text.trim().split(';')
            val expected = when (parts.firstOrNull()) {
                "FELLAS1" -> 5
                "FELLAS2" -> 6
                "FELLAS3" -> 10
                else -> return null
            }
            if (parts.size != expected) return null
            val accent = ColorMath.parseHex(parts[1]) ?: return null
            val background = if (parts[2] == "-") -1 else ColorMath.parseHex(parts[2]) ?: return null
            val depth = parts[3].toIntOrNull()?.takeIf { it in 0..12 } ?: return null
            val corner = parts[4].toIntOrNull()?.takeIf { it in 0..40 } ?: return null
            val style = if (expected >= 6) parts[5].toIntOrNull()?.takeIf { it in 0..MAX_STYLE } ?: return null else 0
            if (expected < 10) return ThemeSpec(accent, background, depth, corner, style)
            val secondary = if (parts[6] == "-") -1 else ColorMath.parseHex(parts[6]) ?: return null
            val shadow = parts[7].toIntOrNull()?.takeIf { it in 0..200 } ?: return null
            val highlight = parts[8].toIntOrNull()?.takeIf { it in 0..200 } ?: return null
            val gradient = if (parts[9] == "-") -1 else ColorMath.parseHex(parts[9]) ?: return null
            return ThemeSpec(accent, background, depth, corner, style, secondary, shadow, highlight, gradient)
        }
    }
}
