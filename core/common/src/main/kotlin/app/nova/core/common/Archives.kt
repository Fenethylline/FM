package app.nova.core.common

import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipFile

/**
 * Looks into and extracts ZIP, TAR, TAR.GZ and GZIP archives. Entry names that would leave the
 * target folder are rejected, links are ignored, and the output is limited by entry count and size.
 */
object Archives {
    data class Info(val entries: List<Zips.Entry>, val files: Int, val folders: Int, val totalBytes: Long, val encrypted: Boolean)

    private const val MAX_ENTRIES = 50_000
    private const val BLOCK = 512

    private enum class Kind { ZIP, TAR, TAR_GZ, GZ }

    private fun kind(file: File): Kind? {
        val name = file.name.lowercase()
        return when {
            name.endsWith(".zip") -> Kind.ZIP
            name.endsWith(".tar") -> Kind.TAR
            name.endsWith(".tar.gz") || name.endsWith(".tgz") -> Kind.TAR_GZ
            name.endsWith(".gz") -> Kind.GZ
            else -> null
        }
    }

    fun supports(file: File) = kind(file) != null

    fun baseName(file: File): String {
        val name = file.name
        val suffix = listOf(".tar.gz", ".tgz", ".tar.bz2", ".tbz2", ".tar.xz", ".txz", ".tar", ".zip", ".gz", ".bz2", ".xz", ".7z", ".rar").firstOrNull { name.lowercase().endsWith(it) }
        return name.dropLast(suffix?.length ?: 0).ifBlank { "archive" }
    }

    /** Calls [visit] for every entry; the stream is only valid during the call. */
    private fun walk(archive: File, visit: (Zips.Entry, () -> InputStream) -> Unit) {
        var count = 0
        fun checked(entry: Zips.Entry, open: () -> InputStream) {
            if (++count > MAX_ENTRIES) throw IOException("Too many entries")
            visit(entry, open)
        }
        when (kind(archive)) {
            Kind.ZIP -> ZipFile(archive).use { zip ->
                for (entry in zip.entries()) {
                    checked(Zips.Entry(entry.name, entry.size.coerceAtLeast(0), entry.isDirectory)) { zip.getInputStream(entry) }
                }
            }
            Kind.TAR -> archive.inputStream().buffered().use { tar(it, ::checked) }
            Kind.TAR_GZ -> GZIPInputStream(archive.inputStream().buffered()).use { tar(it, ::checked) }
            Kind.GZ -> {
                // A plain gzip file holds one stream whose size is only known after reading it.
                val entry = Zips.Entry(baseName(archive), 0, false)
                checked(entry) { GZIPInputStream(archive.inputStream().buffered()) }
            }
            null -> throw IOException("Unsupported archive")
        }
    }

    private class Limited(private val source: InputStream, var left: Long) : InputStream() {
        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (left <= 0) return -1
            val read = source.read(buffer, offset, minOf(length.toLong(), left).toInt())
            if (read < 0) throw IOException("Unexpected end of archive")
            left -= read
            return read
        }
    }

    private fun tar(input: InputStream, visit: (Zips.Entry, () -> InputStream) -> Unit) {
        val data = DataInputStream(input)
        val header = ByteArray(BLOCK)
        var longName: String? = null
        fun field(from: Int, length: Int): String {
            val end = (from until from + length).firstOrNull { header[it] == 0.toByte() } ?: (from + length)
            return String(header, from, end - from, Charsets.UTF_8)
        }
        fun skip(input: InputStream) {
            val buffer = ByteArray(8192)
            while (input.read(buffer) >= 0) Unit
        }
        while (true) {
            val first = data.read()
            if (first < 0) return
            header[0] = first.toByte()
            data.readFully(header, 1, BLOCK - 1)
            if (header.all { it == 0.toByte() }) return

            val expected = field(148, 8).trim().toIntOrNull(8) ?: throw IOException("Damaged TAR")
            val actual = header.indices.sumOf { if (it in 148 until 156) 32 else header[it].toInt() and 0xFF }
            if (expected != actual) throw IOException("Damaged TAR")
            val size = field(124, 12).trim().ifEmpty { "0" }.toLongOrNull(8) ?: throw IOException("Unsupported TAR")
            val type = header[156].toInt().toChar()
            val prefix = if (field(257, 6).startsWith("ustar")) field(345, 155) else ""
            val short = field(0, 100).let { if (prefix.isEmpty()) it else "$prefix/$it" }
            val body = Limited(data, size)
            when (type) {
                'L' -> {
                    if (size > 4096) throw IOException("Name too long")
                    longName = String(body.readBytes(), Charsets.UTF_8).trimEnd('\u0000')
                }
                'x' -> {
                    if (size > 65536) throw IOException("Header too large")
                    // PAX records look like "25 path=folder/name\n".
                    String(body.readBytes(), Charsets.UTF_8).lineSequence()
                        .firstOrNull { it.substringAfter(' ').startsWith("path=") }
                        ?.let { longName = it.substringAfter("path=") }
                }
                '0', '\u0000', '5' -> {
                    val name = longName ?: short
                    longName = null
                    val directory = type == '5' || name.endsWith("/")
                    visit(Zips.Entry(name, if (directory) 0 else size, directory)) { body }
                }
                else -> longName = null // links and devices are never created
            }
            skip(body)
            var padding = (BLOCK - size % BLOCK) % BLOCK
            while (padding > 0) {
                data.readByte()
                padding--
            }
        }
    }

    /** Something that calls the visitor once per entry; the stream is only valid during the call. */
    fun interface Walker {
        fun walk(visit: (Zips.Entry, () -> InputStream) -> Unit)
    }

    /** The built-in readers (ZIP, TAR, TAR.GZ, GZ) as a walker. */
    fun extractFromWalker(archive: File, visit: (Zips.Entry, () -> InputStream) -> Unit) = walk(archive, visit)

    fun info(archive: File, limit: Int = 1000): Info =
        infoFrom(Walker { visit -> walk(archive, visit) }, encrypted(archive), limit)

    fun infoFrom(walker: Walker, encrypted: Boolean, limit: Int = 1000): Info {
        val entries = mutableListOf<Zips.Entry>()
        var files = 0
        var folders = 0
        var total = 0L
        walker.walk { entry, _ ->
            if (entries.size < limit) entries += entry
            if (entry.directory) folders++ else files++
            total += entry.size
        }
        return Info(entries, files, folders, total, encrypted)
    }

    /** Looks at the first ZIP local header's "encrypted" bit. */
    fun encrypted(archive: File): Boolean {
        if (kind(archive) != Kind.ZIP) return false
        val header = ByteArray(8)
        archive.inputStream().use { if (it.read(header) < 8) return false }
        return header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte() && header[6].toInt() and 1 != 0
    }

    fun extract(
        archive: File,
        parent: File,
        name: String = baseName(archive),
        selected: Set<String>? = null,
        maxBytes: Long = parent.usableSpace - 50_000_000,
        progress: (Long) -> Boolean = { true },
    ): File {
        if (encrypted(archive)) throw IOException("Encrypted archives need a password")
        return extractFrom(Walker { visit -> walk(archive, visit) }, parent, name, selected, maxBytes, progress)
    }

    /**
     * Extracts into a new folder [name] inside [parent]. [selected] limits the extraction to those
     * entry names (a folder includes its contents). [progress] receives written byte counts and
     * returns false to cancel. Nothing is left behind on failure.
     */
    fun extractFrom(
        walker: Walker,
        parent: File,
        name: String,
        selected: Set<String>? = null,
        maxBytes: Long = parent.usableSpace - 50_000_000,
        progress: (Long) -> Boolean = { true },
    ): File {
        if (!FileOps.isValidName(name)) throw IOException("Invalid name")
        val target = FileOps.uniqueTarget(parent, name)
        if (!target.mkdirs()) throw IOException("Cannot create folder")
        val root = target.canonicalPath + File.separator
        var written = 0L
        var count = 0
        var entries = 0
        try {
            walker.walk { entry, open ->
                if (++entries > MAX_ENTRIES) throw IOException("Too many entries")
                val clean = entry.name.replace('\\', '/')
                if (selected != null && selected.none { clean == it || (it.endsWith("/") && clean.startsWith(it)) }) return@walk
                val out = File(target, clean)
                if (!(out.canonicalPath + File.separator).startsWith(root)) throw IOException("Unsafe entry")
                count++
                if (entry.directory) {
                    out.mkdirs()
                    return@walk
                }
                out.parentFile?.mkdirs()
                if (out.exists()) throw IOException("Duplicate entry")
                out.outputStream().use { sink ->
                    val source = open()
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        written += read
                        if (written > maxBytes) throw IOException("Not enough space")
                        sink.write(buffer, 0, read)
                        if (!progress(read.toLong())) throw IOException("Cancelled")
                    }
                }
            }
            if (count == 0) throw IOException("Nothing to extract")
        } catch (e: Exception) {
            target.deleteRecursively()
            throw IOException(e.message ?: "Cannot extract", e)
        }
        return target
    }
}
