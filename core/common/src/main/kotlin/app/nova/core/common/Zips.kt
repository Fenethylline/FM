package app.nova.core.common

import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object Zips {
    fun zip(sources: List<File>, directory: File, name: String, level: Int = -1): File {
        val into = directory.canonicalPath + File.separator
        for (source in sources) {
            if (source.isDirectory && into.startsWith(source.canonicalPath + File.separator)) {
                throw IOException("Archive would contain itself")
            }
        }
        val target = FileOps.uniqueTarget(directory, name)
        try {
            ZipOutputStream(target.outputStream().buffered()).use { out ->
                out.setLevel(level)
                for (source in sources) add(out, source, source.name)
            }
        } catch (e: IOException) {
            target.delete()
            throw e
        }
        return target
    }

    private fun add(out: ZipOutputStream, file: File, path: String) {
        if (file.isDirectory) {
            out.putNextEntry(ZipEntry("$path/"))
            out.closeEntry()
            val children = file.listFiles() ?: throw IOException("Cannot read ${file.name}")
            for (child in children) add(out, child, "$path/${child.name}")
        } else {
            out.putNextEntry(ZipEntry(path))
            file.inputStream().use { it.copyTo(out) }
            out.closeEntry()
        }
    }

    data class Entry(val name: String, val size: Long, val directory: Boolean)

    /** Reads the table of contents without extracting. At most [limit] entries are returned. */
    fun list(archive: File, limit: Int = 500): List<Entry> = java.util.zip.ZipFile(archive).use { zip ->
        zip.entries().asSequence().take(limit).map { Entry(it.name, it.size.coerceAtLeast(0), it.isDirectory) }.toList()
    }

    /** Extracts into a new folder next to the archive. Entries that escape it are rejected. */
    fun unzip(archive: File, directory: File): File {
        val target = FileOps.uniqueTarget(directory, archive.nameWithoutExtension.ifBlank { "archive" })
        if (!target.mkdir()) throw IOException("Cannot create folder")
        val root = target.canonicalPath + File.separator
        try {
            var count = 0
            ZipInputStream(archive.inputStream().buffered()).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    val out = File(target, entry.name)
                    if (!out.canonicalPath.startsWith(root)) throw IOException("Unsafe entry")
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { input.copyTo(it) }
                    }
                    count++
                }
            }
            if (count == 0) throw IOException("Not a readable ZIP")
        } catch (e: Exception) {
            target.deleteRecursively()
            throw IOException("Cannot extract", e)
        }
        return target
    }
}
