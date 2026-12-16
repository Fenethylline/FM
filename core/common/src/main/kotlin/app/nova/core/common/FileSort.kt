package app.nova.core.common

data class FileEntry(
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedMillis: Long,
    /** 0 is the most recently opened file; Int.MAX_VALUE means never opened in the app. */
    val openedRank: Int = Int.MAX_VALUE,
) {
    val extension: String
        get() = if (isDirectory) "" else name.substringAfterLast('.', "").lowercase()
}

enum class SortKey { NAME, SIZE, DATE, TYPE, OPENED }

/** Folders always come first; ties fall back to a natural name order (2 before 10). */
fun List<FileEntry>.sortedFor(key: SortKey, ascending: Boolean = true): List<FileEntry> {
    val byName = Comparator<FileEntry> { a, b -> naturalCompare(a.name, b.name) }
    val primary: Comparator<FileEntry> = when (key) {
        SortKey.NAME -> byName
        SortKey.SIZE -> compareBy { it.sizeBytes }
        SortKey.DATE -> compareBy { it.modifiedMillis }
        SortKey.TYPE -> compareBy { it.extension }
        SortKey.OPENED -> compareBy { it.openedRank }
    }
    val directed = if (ascending) primary else primary.reversed()
    return sortedWith(compareBy<FileEntry> { !it.isDirectory }.then(directed).then(byName))
}

fun naturalCompare(a: String, b: String): Int {
    var i = 0
    var j = 0
    while (i < a.length && j < b.length) {
        if (a[i].isDigit() && b[j].isDigit()) {
            var endA = i
            var endB = j
            while (endA < a.length && a[endA].isDigit()) endA++
            while (endB < b.length && b[endB].isDigit()) endB++
            val result = a.substring(i, endA).toBigInteger().compareTo(b.substring(j, endB).toBigInteger())
            if (result != 0) return result
            i = endA
            j = endB
        } else {
            val result = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
            if (result != 0) return result
            i++
            j++
        }
    }
    return (a.length - i).compareTo(b.length - j)
}
