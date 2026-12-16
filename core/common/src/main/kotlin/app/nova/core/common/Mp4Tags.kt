package app.nova.core.common

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * Reads and writes the iTunes-style tags (title, artist, album, year, genre, track, cover) of M4A files.
 * Everything else in the file is copied unchanged. When the moov box sits before the audio data,
 * the chunk offsets are shifted so playback keeps working. Unusual layouts are refused.
 */
object Mp4Tags {
    private const val MAX_MOOV = 64 * 1024 * 1024

    private class Box(val type: String, val start: Long, val size: Long, val headerSize: Int) {
        val end get() = start + size
        val bodyStart get() = start + headerSize
    }

    private fun readBox(file: RandomAccessFile, at: Long, limit: Long): Box? {
        if (at + 8 > limit) return null
        file.seek(at)
        var size = file.readInt().toLong() and 0xFFFFFFFFL
        val bytes = ByteArray(4)
        file.readFully(bytes)
        val type = String(bytes, Charsets.ISO_8859_1)
        var header = 8
        if (size == 1L) {
            size = file.readLong()
            header = 16
        } else if (size == 0L) {
            size = limit - at
        }
        if (size < header || at + size > limit) throw IOException("Damaged file")
        return Box(type, at, size, header)
    }

    private fun children(file: RandomAccessFile, from: Long, to: Long): List<Box> {
        val list = mutableListOf<Box>()
        var at = from
        while (true) {
            val box = readBox(file, at, to) ?: break
            list += box
            at = box.end
        }
        return list
    }

    private fun find(boxes: List<Box>, type: String) = boxes.firstOrNull { it.type == type }

    private fun text(item: ByteArray): String {
        // data box: size, "data", 4 bytes type, 4 bytes locale, then the value.
        if (item.size < 16) return ""
        return String(item, 16, item.size - 16, Charsets.UTF_8)
    }

    fun read(source: File): Tags = RandomAccessFile(source, "r").use { file ->
        val top = children(file, 0, file.length())
        val moov = find(top, "moov") ?: throw IOException("No moov")
        val udta = find(children(file, moov.bodyStart, moov.end), "udta") ?: return Tags()
        val meta = find(children(file, udta.bodyStart, udta.end), "meta") ?: return Tags()
        val ilst = find(children(file, meta.bodyStart + 4, meta.end), "ilst") ?: return Tags()
        val values = mutableMapOf<String, String>()
        for (item in children(file, ilst.bodyStart, ilst.end)) {
            val data = find(children(file, item.bodyStart, item.end), "data") ?: continue
            if (data.size > 1_000_000) continue
            file.seek(data.start)
            val bytes = ByteArray(data.size.toInt())
            file.readFully(bytes)
            if (item.type == "trkn") {
                if (bytes.size >= 22) values[item.type] = (((bytes[18].toInt() and 0xFF) shl 8) or (bytes[19].toInt() and 0xFF)).toString()
            } else {
                values[item.type] = text(bytes)
            }
        }
        val a = 0xA9.toChar()
        Tags(
            title = values["${a}nam"].orEmpty(),
            artist = values["${a}ART"].orEmpty(),
            album = values["${a}alb"].orEmpty(),
            year = values["${a}day"].orEmpty(),
            genre = values["${a}gen"].orEmpty(),
            track = values["trkn"].orEmpty(),
        )
    }

    private fun box(type: String, body: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).apply {
            writeInt(body.size + 8)
            write(type.toByteArray(Charsets.ISO_8859_1))
            write(body)
        }
        return out.toByteArray()
    }

    private fun dataBox(kind: Int, value: ByteArray): ByteArray {
        val body = ByteArrayOutputStream()
        DataOutputStream(body).apply {
            writeInt(kind)
            writeInt(0)
            write(value)
        }
        return box("data", body.toByteArray())
    }

    private fun item(type: String, kind: Int, value: ByteArray) = box(type, dataBox(kind, value))

    /** Writes [source] with the new tags into [target], which must not exist yet. */
    fun write(source: File, target: File, tags: Tags) {
        if (target.exists()) throw IOException("Target exists")
        RandomAccessFile(source, "r").use { file ->
            val length = file.length()
            val top = children(file, 0, length)
            val moov = find(top, "moov") ?: throw IOException("No moov")
            if (moov.size > MAX_MOOV) throw IOException("Header too large")
            val moovBytes = ByteArray(moov.size.toInt()).also { file.seek(moov.start); file.readFully(it) }
            val inner = children(file, moov.bodyStart, moov.end)
            val udta = find(inner, "udta")
            val oldMeta = udta?.let { find(children(file, it.bodyStart, it.end), "meta") }
            val oldIlst = oldMeta?.let { find(children(file, it.bodyStart + 4, it.end), "ilst") }

            val a = 0xA9.toChar()
            val edited = linkedMapOf(
                "${a}nam" to tags.title, "${a}ART" to tags.artist, "${a}alb" to tags.album,
                "${a}day" to tags.year, "${a}gen" to tags.genre,
            )
            val kept = ByteArrayOutputStream()
            if (oldIlst != null) {
                for (existing in children(file, oldIlst.bodyStart, oldIlst.end)) {
                    val replaced = existing.type in edited || existing.type == "trkn" || (existing.type == "covr" && tags.cover != null)
                    if (replaced) continue
                    file.seek(existing.start)
                    kept.write(ByteArray(existing.size.toInt()).also { file.readFully(it) })
                }
            }
            for ((type, value) in edited) if (value.isNotBlank()) kept.write(item(type, 1, value.trim().toByteArray(Charsets.UTF_8)))
            tags.track.trim().substringBefore('/').toIntOrNull()?.let { number ->
                kept.write(item("trkn", 0, byteArrayOf(0, 0, (number shr 8).toByte(), number.toByte(), 0, 0, 0, 0)))
            }
            tags.cover?.let { kept.write(item("covr", if (tags.coverMime.endsWith("png")) 14 else 13, it)) }
            val ilst = box("ilst", kept.toByteArray())
            val hdlr = box(
                "hdlr",
                byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0) + "mdirappl".toByteArray() + ByteArray(9),
            )
            val meta = box("meta", byteArrayOf(0, 0, 0, 0) + hdlr + ilst)
            val newUdta = box("udta", meta)

            // New moov = old children without the old udta, plus the new one.
            val body = ByteArrayOutputStream()
            for (child in inner) {
                if (child.type == "udta") continue
                body.write(moovBytes, (child.start - moov.start).toInt(), child.size.toInt())
            }
            body.write(newUdta)
            var newMoov = box("moov", body.toByteArray())
            if (moov.headerSize != 8) throw IOException("Unsupported header")

            val delta = newMoov.size.toLong() - moov.size
            val dataComesAfter = top.any { it.type == "mdat" && it.start > moov.start }
            if (delta != 0L && dataComesAfter) newMoov = shiftOffsets(newMoov, delta)

            try {
                target.outputStream().buffered().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    fun copy(from: Long, to: Long) {
                        file.seek(from)
                        var left = to - from
                        while (left > 0) {
                            val read = file.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                            if (read < 0) throw IOException("Unexpected end of file")
                            out.write(buffer, 0, read)
                            left -= read
                        }
                    }
                    copy(0, moov.start)
                    out.write(newMoov)
                    copy(moov.end, length)
                }
            } catch (e: IOException) {
                target.delete()
                throw e
            }
        }
    }

    /** Adds [delta] to every chunk offset (stco and co64) inside a moov box. */
    private fun shiftOffsets(moov: ByteArray, delta: Long): ByteArray {
        val bytes = moov.copyOf()
        fun int(at: Int) = ((bytes[at].toInt() and 0xFF) shl 24) or ((bytes[at + 1].toInt() and 0xFF) shl 16) or
            ((bytes[at + 2].toInt() and 0xFF) shl 8) or (bytes[at + 3].toInt() and 0xFF)
        fun put(at: Int, value: Long, width: Int) {
            for (i in 0 until width) bytes[at + i] = (value shr (8 * (width - 1 - i))).toByte()
        }
        val containers = setOf("moov", "trak", "mdia", "minf", "stbl", "edts")
        fun walk(from: Int, to: Int) {
            var at = from
            while (at + 8 <= to) {
                val size = int(at)
                val type = String(bytes, at + 4, 4, Charsets.ISO_8859_1)
                if (size < 8 || at + size > to) throw IOException("Damaged file")
                if (type in containers) walk(at + 8, at + size)
                if (type == "stco" || type == "co64") {
                    val count = int(at + 12)
                    val width = if (type == "stco") 4 else 8
                    if (count < 0 || at + 16 + count.toLong() * width > at + size) throw IOException("Damaged file")
                    for (i in 0 until count) {
                        val position = at + 16 + i * width
                        var current = 0L
                        for (k in 0 until width) current = (current shl 8) or (bytes[position + k].toLong() and 0xFF)
                        val moved = current + delta
                        if (width == 4 && moved > 0xFFFFFFFFL) throw IOException("Offsets too large")
                        put(position, moved, width)
                    }
                }
                at += size
            }
        }
        walk(8, bytes.size)
        return bytes
    }
}
