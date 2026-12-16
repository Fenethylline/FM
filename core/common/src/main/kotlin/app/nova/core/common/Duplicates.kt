package app.nova.core.common

import java.io.File
import java.security.MessageDigest

object Duplicates {
    private fun hash(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    /** Groups of identical non-empty files. Only files sharing a size are read. */
    fun find(files: List<File>): List<List<File>> =
        files.filter { it.length() > 0 }.groupBy { it.length() }.values
            .filter { it.size > 1 }
            .flatMap { sameSize ->
                sameSize.mapNotNull { file -> hash(file)?.let { it to file } }
                    .groupBy({ it.first }, { it.second }).values.filter { it.size > 1 }
            }
}
