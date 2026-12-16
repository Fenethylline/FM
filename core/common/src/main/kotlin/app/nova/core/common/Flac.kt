package app.nova.core.common

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException

/**
 * Reads and writes the Vorbis comment and front cover of FLAC files. Audio frames and every other
 * metadata block are copied unchanged; comments that are not edited are kept.
 */
object Flac {
    private const val PADDING = 1
    private const val COMMENT = 4
    private const val PICTURE = 6
    private const val MAX_BLOCK = 0xFFFFFF
    private const val MAX_METADATA = 40 * 1024 * 1024

    private class Block(val type: Int, val data: ByteArray)

    private class Comments(val vendor: String, val entries: List<String>)

    private fun blocks(input: DataInputStream): List<Block> {
        val magic = ByteArray(4)
        input.readFully(magic)
        if (String(magic, Charsets.ISO_8859_1) != "fLaC") throw IOException("Not a FLAC file")
        val blocks = mutableListOf<Block>()
        var total = 0
        do {
            val header = input.readInt()
            val length = header and MAX_BLOCK
            total += length
            if (total > MAX_METADATA) throw IOException("Metadata too large")
            val data = ByteArray(length)
            input.readFully(data)
            blocks += Block((header ushr 24) and 0x7F, data)
        } while (header >= 0) // the top bit marks the last block
        return blocks
    }

    private fun littleInt(input: DataInputStream) = Integer.reverseBytes(input.readInt())

    private fun littleString(input: DataInputStream): String {
        val length = littleInt(input)
        if (length < 0 || length > input.available()) throw IOException("Damaged comment block")
        val bytes = ByteArray(length)
        input.readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    private fun comments(block: Block?): Comments {
        if (block == null) return Comments("FellasFile", emptyList())
        val input = DataInputStream(block.data.inputStream())
        val vendor = littleString(input)
        val count = littleInt(input)
        if (count < 0 || count > input.available() / 4) throw IOException("Damaged comment block")
        return Comments(vendor, List(count) { littleString(input) })
    }

    private fun key(entry: String) = entry.substringBefore('=').uppercase()

    fun read(file: File): Tags = file.inputStream().buffered().use { stream ->
        val entries = comments(blocks(DataInputStream(stream)).firstOrNull { it.type == COMMENT }).entries
        fun value(name: String) = entries.filter { key(it) == name && '=' in it }
            .joinToString("; ") { it.substringAfter('=') }
        Tags(value("TITLE"), value("ARTIST"), value("ALBUM"), value("DATE"), value("GENRE"), value("TRACKNUMBER"))
    }

    /** Writes [source] with the new tags into [target], which must not exist yet. */
    fun write(source: File, target: File, tags: Tags) {
        if (target.exists()) throw IOException("Target exists")
        source.inputStream().buffered().use { stream ->
            val input = DataInputStream(stream)
            val old = blocks(input)
            val previous = comments(old.firstOrNull { it.type == COMMENT })
            val values = linkedMapOf(
                "TITLE" to tags.title,
                "ARTIST" to tags.artist,
                "ALBUM" to tags.album,
                "DATE" to tags.year,
                "GENRE" to tags.genre,
                "TRACKNUMBER" to tags.track,
            )
            val entries = previous.entries.filter { key(it) !in values.keys } +
                values.filterValues { it.isNotBlank() }.map { (name, value) -> "$name=${value.trim()}" }

            val kept = old.filter {
                it.type != COMMENT && it.type != PADDING && !(tags.cover != null && it.type == PICTURE && isFront(it))
            }.toMutableList()
            kept += Block(COMMENT, commentBlock(previous.vendor, entries))
            tags.cover?.let { kept += Block(PICTURE, pictureBlock(it, tags.coverMime)) }
            if (kept.any { it.data.size > MAX_BLOCK }) throw IOException("Tag too large")

            try {
                target.outputStream().buffered().use { raw ->
                    val out = DataOutputStream(raw)
                    out.write("fLaC".toByteArray(Charsets.ISO_8859_1))
                    kept.forEachIndexed { index, block ->
                        val last = if (index == kept.lastIndex) 0x80 else 0
                        out.writeInt(((last or block.type) shl 24) or block.data.size)
                        out.write(block.data)
                    }
                    input.copyTo(out)
                    out.flush()
                }
            } catch (e: IOException) {
                target.delete()
                throw e
            }
        }
    }

    private fun isFront(block: Block) = block.data.size >= 4 && block.data[3].toInt() == 3 &&
        block.data[0].toInt() == 0 && block.data[1].toInt() == 0 && block.data[2].toInt() == 0

    private fun commentBlock(vendor: String, entries: List<String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        fun string(value: String) {
            val encoded = value.toByteArray(Charsets.UTF_8)
            out.writeInt(Integer.reverseBytes(encoded.size))
            out.write(encoded)
        }
        string(vendor)
        out.writeInt(Integer.reverseBytes(entries.size))
        entries.forEach(::string)
        return bytes.toByteArray()
    }

    private fun pictureBlock(picture: ByteArray, mime: String): ByteArray {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        val type = mime.toByteArray(Charsets.ISO_8859_1)
        out.writeInt(3) // front cover
        out.writeInt(type.size)
        out.write(type)
        out.writeInt(0) // empty description
        repeat(4) { out.writeInt(0) } // size and colour depth unknown
        out.writeInt(picture.size)
        out.write(picture)
        return bytes.toByteArray()
    }
}
