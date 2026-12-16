package app.nova.core.common

import java.io.File
import java.io.IOException

/** Plain java.io operations. Nothing here ever overwrites an existing file. */
object FileOps {
    fun isValidName(name: String): Boolean =
        name.isNotBlank() && name != "." && name != ".." && '/' !in name && '\u0000' !in name

    fun uniqueTarget(directory: File, name: String): File {
        var target = File(directory, name)
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        var index = 1
        while (target.exists()) {
            target = File(directory, "${name.substring(0, dot)} ($index)${name.substring(dot)}")
            index++
        }
        return target
    }

    private fun checkNotInside(source: File, directory: File) {
        val from = source.canonicalFile
        val into = directory.canonicalFile
        if (into == from || into.path.startsWith(from.path + File.separator)) {
            throw IOException("Cannot place a folder inside itself")
        }
    }

    /**
     * [onBytes] receives the size of every written block; returning false cancels.
     * A cancelled or failed copy removes its partial result and leaves the source alone.
     */
    fun copy(source: File, directory: File, onBytes: (Long) -> Boolean = { true }): File {
        if (!source.exists()) throw IOException("Source is missing")
        checkNotInside(source, directory)
        val target = uniqueTarget(directory, source.name)
        try {
            copyTree(source, target, onBytes)
        } catch (e: IOException) {
            target.deleteRecursively()
            throw e
        }
        return target
    }

    private fun copyTree(source: File, target: File, onBytes: (Long) -> Boolean) {
        if (source.isDirectory) {
            if (!target.mkdir()) throw IOException("Cannot create ${target.name}")
            val children = source.listFiles() ?: throw IOException("Cannot read ${source.name}")
            for (child in children) copyTree(child, File(target, child.name), onBytes)
        } else {
            source.inputStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        if (!onBytes(read.toLong())) throw IOException("Cancelled")
                    }
                }
            }
        }
    }

    fun move(source: File, directory: File, onBytes: (Long) -> Boolean = { true }): File {
        if (source.parentFile?.canonicalFile == directory.canonicalFile) return source
        checkNotInside(source, directory)
        val target = uniqueTarget(directory, source.name)
        if (source.renameTo(target)) return target
        val copied = copy(source, directory, onBytes)
        delete(source)
        return copied
    }

    fun totalBytes(files: List<File>): Long =
        files.sumOf { root -> root.walkTopDown().filter { it.isFile }.sumOf { it.length() } }

    fun delete(file: File) {
        if (!file.deleteRecursively()) throw IOException("Cannot delete ${file.name}")
    }

    fun rename(file: File, newName: String): File {
        if (!isValidName(newName)) throw IOException("Invalid name")
        val target = File(file.parentFile, newName)
        if (target.exists() || !file.renameTo(target)) throw IOException("Cannot rename")
        return target
    }

    /** Creates an empty file; an existing one is never replaced. */
    fun createFile(directory: File, name: String): File {
        if (!isValidName(name)) throw java.io.IOException("Invalid name")
        val file = File(directory, name)
        if (!file.createNewFile()) throw java.io.IOException("Already exists")
        return file
    }

    fun createFolder(directory: File, name: String): File {
        val target = File(directory, name)
        if (!isValidName(name) || !target.mkdir()) throw IOException("Cannot create folder")
        return target
    }
}
