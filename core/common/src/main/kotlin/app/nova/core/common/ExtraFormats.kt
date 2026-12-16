package app.nova.core.common

import java.io.File
import java.io.IOException
import java.io.InputStream
import org.apache.commons.compress.PasswordRequiredException
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream

/** BZIP2, XZ, TAR.BZ2, TAR.XZ and 7Z (with or without a password), read and written through Apache Commons Compress. */
object ExtraFormats {
    private enum class Kind { BZ2, TAR_BZ2, XZ, TAR_XZ, SEVEN_Z }

    private fun kind(file: File): Kind? {
        val name = file.name.lowercase()
        return when {
            name.endsWith(".tar.bz2") || name.endsWith(".tbz2") -> Kind.TAR_BZ2
            name.endsWith(".bz2") -> Kind.BZ2
            name.endsWith(".tar.xz") || name.endsWith(".txz") -> Kind.TAR_XZ
            name.endsWith(".xz") -> Kind.XZ
            name.endsWith(".7z") -> Kind.SEVEN_Z
            else -> null
        }
    }

    fun supports(file: File) = kind(file) != null

    private fun tar(input: InputStream, visit: (Zips.Entry, () -> InputStream) -> Unit) {
        TarArchiveInputStream(input).use { tar ->
            while (true) {
                val entry = tar.nextEntry ?: break
                // Links and devices are never created.
                if (!entry.isFile && !entry.isDirectory) continue
                visit(Zips.Entry(entry.name, if (entry.isDirectory) 0 else entry.size, entry.isDirectory)) { tar }
            }
        }
    }

    /** Throws [PasswordRequiredException] or an IOException for a wrong password. */
    fun walker(archive: File, password: String? = null): Archives.Walker = Archives.Walker { visit ->
        when (kind(archive)) {
            Kind.BZ2 -> BZip2CompressorInputStream(archive.inputStream().buffered()).use { stream ->
                visit(Zips.Entry(Archives.baseName(archive), 0, false)) { stream }
            }
            Kind.XZ -> XZCompressorInputStream(archive.inputStream().buffered()).use { stream ->
                visit(Zips.Entry(Archives.baseName(archive), 0, false)) { stream }
            }
            Kind.TAR_BZ2 -> tar(BZip2CompressorInputStream(archive.inputStream().buffered()), visit)
            Kind.TAR_XZ -> tar(XZCompressorInputStream(archive.inputStream().buffered()), visit)
            Kind.SEVEN_Z -> {
                @Suppress("DEPRECATION")
                val seven = if (password.isNullOrEmpty()) SevenZFile(archive) else SevenZFile(archive, password.toCharArray())
                seven.use {
                    while (true) {
                        val entry = it.nextEntry ?: break
                        if (entry.isAntiItem) continue
                        visit(Zips.Entry(entry.name, if (entry.isDirectory) 0 else entry.size, entry.isDirectory)) { it.getInputStream(entry) }
                    }
                }
            }
            null -> throw IOException("Unsupported archive")
        }
    }

    /** True when a 7Z file cannot be read without a password. */
    fun needsPassword(archive: File): Boolean {
        if (kind(archive) != Kind.SEVEN_Z) return false
        return try {
            @Suppress("DEPRECATION")
            SevenZFile(archive).use { it.nextEntry }
            false
        } catch (e: PasswordRequiredException) {
            true
        }
    }

    /** Creates a 7Z archive. [store] only stores the files without compressing them. */
    fun create7z(sources: List<File>, directory: File, name: String, store: Boolean = false): File {
        val into = directory.canonicalPath + File.separator
        for (source in sources) {
            if (source.isDirectory && into.startsWith(source.canonicalPath + File.separator)) {
                throw IOException("Archive would contain itself")
            }
        }
        val target = FileOps.uniqueTarget(directory, name)
        try {
            @Suppress("DEPRECATION")
            SevenZOutputFile(target).use { out ->
                if (store) out.setContentCompression(SevenZMethod.COPY)
                fun add(file: File, path: String) {
                    out.putArchiveEntry(out.createArchiveEntry(file, if (file.isDirectory) "$path/" else path))
                    if (file.isDirectory) {
                        out.closeArchiveEntry()
                        for (child in file.listFiles() ?: throw IOException("Cannot read ${file.name}")) add(child, "$path/${child.name}")
                    } else {
                        file.inputStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                out.write(buffer, 0, read)
                            }
                        }
                        out.closeArchiveEntry()
                    }
                }
                for (source in sources) add(source, source.name)
            }
        } catch (e: Exception) {
            target.delete()
            throw IOException(e.message ?: "Cannot create archive", e)
        }
        return target
    }
}
