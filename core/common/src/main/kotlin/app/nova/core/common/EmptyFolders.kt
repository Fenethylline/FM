package app.nova.core.common

import java.io.File

/** Folders with nothing inside. Hidden folders and Android/ are left alone. */
fun emptyFolders(root: File, limit: Int = 500, keepGoing: () -> Boolean = { true }): List<File> {
    val found = mutableListOf<File>()
    val pending = ArrayDeque(listOf(root))
    while (pending.isNotEmpty() && found.size < limit && keepGoing()) {
        val folder = pending.removeFirst()
        val children = folder.listFiles() ?: continue
        if (children.isEmpty() && folder != root) found += folder
        children.filter { it.isDirectory && !it.name.startsWith(".") && !(folder == root && it.name == "Android") }
            .filter { it.canonicalFile == File(folder.canonicalFile, it.name) } // do not follow links
            .forEach(pending::add)
    }
    return found
}
