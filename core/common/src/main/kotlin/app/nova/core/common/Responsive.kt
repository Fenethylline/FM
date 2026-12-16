package app.nova.core.common

/** Window size rules shared by every screen. All widths are in dp. */
object Responsive {
    enum class Width { COMPACT, MEDIUM, EXPANDED }

    fun widthClass(widthDp: Int): Width = when {
        widthDp < 600 -> Width.COMPACT
        widthDp < 840 -> Width.MEDIUM
        else -> Width.EXPANDED
    }

    /** How many cells of at least [minCellDp] fit, kept inside [min]..[max]. */
    fun columns(widthDp: Int, minCellDp: Int, min: Int = 1, max: Int = 8): Int =
        (widthDp / minCellDp.coerceAtLeast(1)).coerceIn(min, max)
}

enum class AgeUnit { NOW, MINUTES, HOURS, DAYS, OLDER }

data class Age(val unit: AgeUnit, val value: Int)

/** How long ago something happened; OLDER means a date reads better. */
fun ageOf(thenMillis: Long, nowMillis: Long): Age {
    val minutes = (nowMillis - thenMillis).coerceAtLeast(0) / 60_000
    return when {
        minutes < 1 -> Age(AgeUnit.NOW, 0)
        minutes < 60 -> Age(AgeUnit.MINUTES, minutes.toInt())
        minutes < 24 * 60 -> Age(AgeUnit.HOURS, (minutes / 60).toInt())
        minutes < 7 * 24 * 60 -> Age(AgeUnit.DAYS, (minutes / 1440).toInt())
        else -> Age(AgeUnit.OLDER, 0)
    }
}

/** Puts [value] first, without duplicates, keeping at most [limit] entries. */
fun pushRecent(list: List<String>, value: String, limit: Int): List<String> =
    (listOf(value) + list.filter { it != value }).take(limit)
