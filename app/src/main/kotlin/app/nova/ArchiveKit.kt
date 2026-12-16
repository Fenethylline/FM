package app.nova

import app.nova.core.common.Archives
import app.nova.core.common.ExtraFormats
import app.nova.core.common.FileOps
import app.nova.core.common.Zips
import com.github.junrar.Archive
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.PasswordRequiredException

/** One entry point for every archive format the app understands. */
object ArchiveKit {
    private fun isRar(file: File) = file.name.lowercase().endsWith(".rar")
    private fun isZip(file: File) = file.name.lowercase().endsWith(".zip")

    fun supports(file: File) = Archives.supports(file) || ExtraFormats.supports(file) || isRar(file)

    /** RAR 4 and below; each file is unpacked to a temporary file first. */
    private fun rar(archive: File, password: String?): Archives.Walker = Archives.Walker { visit ->
        val opened = if (password.isNullOrEmpty()) Archive(archive) else Archive(archive, password)
        opened.use { rar ->
            for (header in rar.fileHeaders) {
                val entry = Zips.Entry(header.fileName.replace('\\', '/'), if (header.isDirectory) 0 else header.fullUnpackSize, header.isDirectory)
                visit(entry) {
                    val temporary = File.createTempFile("rar", ".tmp")
                    try {
                        temporary.outputStream().use { rar.extractFile(header, it) }
                    } catch (e: Exception) {
                        temporary.delete()
                        throw e
                    }
                    object : FileInputStream(temporary) {
                        override fun close() {
                            super.close()
                            temporary.delete()
                        }
                    }
                }
            }
        }
    }

    private fun zip(archive: File, password: String): Archives.Walker = Archives.Walker { visit ->
        val file = ZipFile(archive, password.toCharArray())
        for (header in file.fileHeaders) {
            val entry = Zips.Entry(header.fileName, if (header.isDirectory) 0 else header.uncompressedSize.coerceAtLeast(0), header.isDirectory)
            visit(entry) { file.getInputStream(header) as InputStream }
        }
    }

    private fun walker(archive: File, password: String): Archives.Walker = when {
        isRar(archive) -> rar(archive, password)
        isZip(archive) && password.isNotEmpty() -> zip(archive, password)
        ExtraFormats.supports(archive) -> ExtraFormats.walker(archive, password)
        else -> Archives.Walker { visit -> Archives.extractFromWalker(archive, visit) }
    }

    private fun needsPassword(archive: File): Boolean = when {
        isRar(archive) -> runCatching { Archive(archive).use { rar -> rar.fileHeaders.any { it.isEncrypted } } }.getOrDefault(true)
        isZip(archive) -> Archives.encrypted(archive)
        else -> ExtraFormats.needsPassword(archive)
    }

    /** [Archives.Info.encrypted] is true when a password is needed and was not given or is wrong. */
    fun info(archive: File, password: String = ""): Archives.Info {
        val locked = needsPassword(archive)
        if (locked && password.isEmpty()) return Archives.Info(emptyList(), 0, 0, 0, true)
        return try {
            Archives.infoFrom(walker(archive, password), false)
        } catch (e: PasswordRequiredException) {
            Archives.Info(emptyList(), 0, 0, 0, true)
        }
    }

    fun extract(
        archive: File,
        parent: File,
        name: String,
        selected: Set<String>?,
        password: String,
        progress: (Long) -> Boolean,
    ): File {
        if (!isRar(archive) && !isZip(archive) && !ExtraFormats.supports(archive)) {
            return Archives.extract(archive, parent, name, selected, progress = progress)
        }
        return Archives.extractFrom(walker(archive, password), parent, name, selected, progress = progress)
    }

    /** A ZIP with a password uses AES-256; every ZIP can be stored or compressed harder. */
    fun createZip(sources: List<File>, directory: File, name: String, level: Int, password: String): File {
        if (password.isEmpty()) return Zips.zip(sources, directory, name, level)
        val into = directory.canonicalPath + File.separator
        for (source in sources) {
            if (source.isDirectory && into.startsWith(source.canonicalPath + File.separator)) {
                throw IOException("Archive would contain itself")
            }
        }
        val target = FileOps.uniqueTarget(directory, name)
        try {
            val parameters = ZipParameters().apply {
                isEncryptFiles = true
                encryptionMethod = EncryptionMethod.AES
                aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                if (level == 0) compressionMethod = CompressionMethod.STORE
                compressionLevel = if (level == 9) CompressionLevel.MAXIMUM else CompressionLevel.NORMAL
            }
            val zip = ZipFile(target, password.toCharArray())
            for (source in sources) {
                if (source.isDirectory) zip.addFolder(source, parameters) else zip.addFile(source, parameters)
            }
        } catch (e: Exception) {
            target.delete()
            throw IOException(e.message ?: "Cannot create archive", e)
        }
        return target
    }

    fun create7z(sources: List<File>, directory: File, name: String, level: Int): File =
        ExtraFormats.create7z(sources, directory, name, store = level == 0)
}
