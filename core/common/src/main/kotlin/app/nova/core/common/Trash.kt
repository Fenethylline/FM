package app.nova.core.common

import java.io.File
import java.io.IOException

data class TrashEntry(val id: String, val file: File, val originalPath: String, val deletedMillis: Long)

/** App-managed trash. Each item is <dir>/<id>/<name>, with its original path in <dir>/<id>.info. */
class Trash(private val directory: File) {
    private fun info(id: String) = File(directory, "$id.info")

    fun put(file: File) {
        val source = file.canonicalFile
        val trash = directory.canonicalFile
        if (source.path.startsWith(trash.path + File.separator) || trash.path == source.path ||
            trash.path.startsWith(source.path + File.separator)
        ) {
            throw IOException("Cannot trash the trash")
        }
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create trash")
        var number = System.currentTimeMillis()
        while (File(directory, "$number").exists() || info("$number").exists()) number++
        val id = "$number"
        val slot = File(directory, id)
        if (!slot.mkdir()) throw IOException("Cannot create trash entry")
        info(id).writeText(file.absolutePath)
        try {
            FileOps.move(file, slot)
        } finally {
            // Only tidy up an entry that received nothing; never remove a copy that may be the only one.
            if (slot.list()?.isEmpty() == true) {
                slot.delete()
                info(id).delete()
            }
        }
    }

    fun list(): List<TrashEntry> =
        directory.listFiles().orEmpty().filter { it.isDirectory }.mapNotNull { slot ->
            val file = slot.listFiles()?.firstOrNull() ?: return@mapNotNull null
            val record = info(slot.name)
            if (!record.isFile) return@mapNotNull null
            TrashEntry(slot.name, file, record.readText(), slot.name.toLongOrNull() ?: 0)
        }.sortedByDescending { it.deletedMillis }

    fun restore(entry: TrashEntry) {
        val parent = File(entry.originalPath).parentFile ?: throw IOException("Unknown origin")
        if (!parent.isDirectory && !parent.mkdirs()) throw IOException("Cannot recreate folder")
        FileOps.move(entry.file, parent)
        remove(entry.id)
    }

    fun deleteForever(entry: TrashEntry) {
        FileOps.delete(entry.file)
        remove(entry.id)
    }

    private fun remove(id: String) {
        File(directory, id).delete()
        info(id).delete()
    }
}
