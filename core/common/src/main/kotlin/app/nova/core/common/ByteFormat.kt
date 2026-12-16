package app.nova.core.common

import java.text.NumberFormat
import java.util.Locale

enum class ByteUnit { B, KB, MB, GB, TB }

data class ByteSize(val number: String, val unit: ByteUnit)

/** Decimal units, as Android's own storage settings use. The unit label is localised by the UI. */
fun formatBytes(bytes: Long, locale: Locale): ByteSize {
    require(bytes >= 0) { "bytes must not be negative" }
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 999.95 && unit < ByteUnit.entries.lastIndex) {
        value /= 1000
        unit++
    }
    val format = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 }
    return ByteSize(format.format(value), ByteUnit.entries[unit])
}
