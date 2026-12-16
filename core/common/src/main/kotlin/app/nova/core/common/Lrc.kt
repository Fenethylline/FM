package app.nova.core.common

data class LyricLine(val timeMillis: Long, val text: String)

object Lrc {
    private val TAG = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun parse(text: String): List<LyricLine> = text.lineSequence().flatMap { line ->
        val tags = TAG.findAll(line).toList()
        val words = TAG.replace(line, "").trim()
        tags.asSequence().map { match ->
            val (minutes, seconds, fraction) = match.destructured
            val millis = fraction.padEnd(3, '0').toLong()
            LyricLine(minutes.toLong() * 60_000 + seconds.toLong() * 1000 + millis, words)
        }
    }.sortedBy { it.timeMillis }.toList()
}

private val stamp = Regex("^\\[\\d{1,3}:\\d{2}(\\.\\d{1,3})?]")

/**
 * Puts the time [millis] in front of the line holding [cursor], replacing an earlier time.
 * Returns the new text and a cursor at the start of the following line.
 */
fun stampLine(text: String, cursor: Int, millis: Long): Pair<String, Int> {
    val at = cursor.coerceIn(0, text.length)
    val start = text.lastIndexOf('\n', at - 1).let { if (at == 0 || it < 0) 0 else it + 1 }
    val end = text.indexOf('\n', start).let { if (it < 0) text.length else it }
    val words = text.substring(start, end).replace(stamp, "")
    val time = millis.coerceAtLeast(0)
    val tag = "[%02d:%02d.%02d]".format(java.util.Locale.US, time / 60_000, time / 1000 % 60, time / 10 % 100)
    val result = text.substring(0, start) + tag + words + text.substring(end)
    val next = start + tag.length + words.length + 1
    return result to next.coerceAtMost(result.length)
}
