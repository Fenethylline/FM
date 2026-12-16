package app.nova.core.common

import kotlin.math.pow

/** Colours are opaque 0xRRGGBB integers so this logic stays free of Android types. */
object ColorMath {
    private val HEX = Regex("#?([0-9a-fA-F]{6})")

    fun parseHex(text: String): Int? =
        HEX.matchEntire(text.trim())?.groupValues?.get(1)?.toInt(16)

    fun toHex(rgb: Int): String = "#" + (rgb and 0xFFFFFF).toString(16).padStart(6, '0').uppercase()

    fun luminance(rgb: Int): Double {
        fun channel(shift: Int): Double {
            val c = ((rgb shr shift) and 0xFF) / 255.0
            return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }

    /** WCAG contrast ratio, 1.0 to 21.0. */
    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    /** Black or white, whichever reads better; always at least 4.5:1. */
    fun onColor(background: Int): Int =
        if (contrast(background, 0x000000) >= contrast(background, 0xFFFFFF)) 0x000000 else 0xFFFFFF

    fun mix(from: Int, to: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        fun channel(shift: Int): Int {
            val a = (from shr shift) and 0xFF
            val b = (to shr shift) and 0xFF
            return (a + (b - a) * t + 0.5f).toInt() shl shift
        }
        return channel(16) or channel(8) or channel(0)
    }

    /** Moves [color] towards black or white until it reads against [background] at the given contrast ratio. */
    fun readable(color: Int, background: Int, minimum: Double = 3.0): Int {
        if (contrast(color, background) >= minimum) return color
        val target = onColor(background)
        var step = 1
        while (step <= 20) {
            val candidate = mix(color, target, step / 20f)
            if (contrast(candidate, background) >= minimum) return candidate
            step++
        }
        return target
    }
}
