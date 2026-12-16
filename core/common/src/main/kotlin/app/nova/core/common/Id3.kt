package app.nova.core.common

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/** A null [cover] on write keeps whatever picture the file already has. */
class Tags(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val year: String = "",
    val genre: String = "",
    val track: String = "",
    val cover: ByteArray? = null,
    val coverMime: String = "image/jpeg",
)

/**
 * Reads and writes the ID3v2.3 / 2.4 tag of MP3 files. Frames it does not edit are carried over.
 * Tags using features it cannot rewrite faithfully are refused instead of being damaged.
 */
object Id3 {
    private class Frame(val id: String, val flags: ByteArray, val data: ByteArray)

    private class Parsed(val version: Int, val frames: List<Frame>, val audioStart: Long)

    private const val MAX_TAG = 20 * 1024 * 1024

    private fun number(bytes: ByteArray, offset: Int, synchsafe: Boolean): Int {
        val shift = if (synchsafe) 7 else 8
        var value = 0
        for (i in 0 until 4) value = (value shl shift) or (bytes[offset + i].toInt() and 0xFF)
        return value
    }

    private fun encode(value: Int, synchsafe: Boolean): ByteArray {
        val shift = if (synchsafe) 7 else 8
        val mask = if (synchsafe) 0x7F else 0xFF
        return ByteArray(4) { ((value shr (shift * (3 - it))) and mask).toByte() }
    }

    private fun parse(file: File): Parsed = RandomAccessFile(file, "r").use { input ->
        val header = ByteArray(10)
        if (input.length() < 10) return Parsed(3, emptyList(), 0)
        input.readFully(header)
        if (String(header, 0, 3, Charsets.ISO_8859_1) != "ID3") return Parsed(3, emptyList(), 0)
        val version = header[3].toInt()
        if (version != 3 && version != 4) throw IOException("Unsupported tag version")
        if (header[5].toInt() and 0xF0 != 0) throw IOException("Unsupported tag features")
        val size = number(header, 6, true)
        if (size < 0 || size > MAX_TAG || size + 10 > input.length()) throw IOException("Damaged tag")
        val body = ByteArray(size)
        input.readFully(body)
        val frames = mutableListOf<Frame>()
        var at = 0
        while (at + 10 <= size && body[at] != 0.toByte()) {
            val id = String(body, at, 4, Charsets.ISO_8859_1)
            val length = number(body, at + 4, version == 4)
            if (length < 0 || at + 10 + length > size) throw IOException("Damaged tag")
            frames += Frame(id, body.copyOfRange(at + 8, at + 10), body.copyOfRange(at + 10, at + 10 + length))
            at += 10 + length
        }
        Parsed(version, frames, size + 10L)
    }

    private fun text(data: ByteArray): String {
        if (data.size < 2) return ""
        val charset = when (data[0].toInt()) {
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> Charsets.ISO_8859_1
        }
        return String(data, 1, data.size - 1, charset).substringBefore('\u0000').trim()
    }

    fun read(file: File): Tags {
        val frames = parse(file).frames
        fun value(vararg ids: String) = ids.firstNotNullOfOrNull { id -> frames.firstOrNull { it.id == id } }
            ?.let { text(it.data) }.orEmpty()
        return Tags(
            title = value("TIT2"),
            artist = value("TPE1"),
            album = value("TALB"),
            year = value("TYER", "TDRC"),
            genre = value("TCON"),
            track = value("TRCK"),
        )
    }

    /** Writes [source] with the new tags into [target], which must not exist yet. */
    fun write(source: File, target: File, tags: Tags) {
        if (target.exists()) throw IOException("Target exists")
        val parsed = parse(source)
        val modern = parsed.version == 4
        val values = linkedMapOf(
            "TIT2" to tags.title,
            "TPE1" to tags.artist,
            "TALB" to tags.album,
            (if (modern) "TDRC" else "TYER") to tags.year,
            "TCON" to tags.genre,
            "TRCK" to tags.track,
        )
        val replaced = values.keys + listOf("TYER", "TDRC") + if (tags.cover != null) listOf("APIC") else emptyList()
        val frames = parsed.frames.filter { it.id !in replaced }.toMutableList()
        for ((id, value) in values) {
            if (value.isBlank()) continue
            val data = if (modern) {
                byteArrayOf(3) + value.trim().toByteArray(Charsets.UTF_8)
            } else {
                byteArrayOf(1) + value.trim().toByteArray(Charsets.UTF_16)
            }
            frames += Frame(id, ByteArray(2), data)
        }
        tags.cover?.let { picture ->
            val data = ByteArrayOutputStream()
            data.write(0)
            data.write(tags.coverMime.toByteArray(Charsets.ISO_8859_1))
            data.write(0)
            data.write(3) // front cover
            data.write(0) // empty description
            data.write(picture)
            frames += Frame("APIC", ByteArray(2), data.toByteArray())
        }
        val body = ByteArrayOutputStream()
        for (frame in frames) {
            body.write(frame.id.toByteArray(Charsets.ISO_8859_1))
            body.write(encode(frame.data.size, modern))
            body.write(frame.flags)
            body.write(frame.data)
        }
        if (body.size() > MAX_TAG) throw IOException("Tag too large")

        // An old 128-byte ID3v1 trailer would keep showing the previous names, so it is left out.
        var end = source.length()
        if (end - parsed.audioStart >= 128) {
            RandomAccessFile(source, "r").use {
                it.seek(end - 128)
                val marker = ByteArray(3)
                it.readFully(marker)
                if (String(marker, Charsets.ISO_8859_1) == "TAG") end -= 128
            }
        }
        try {
            target.outputStream().use { out ->
                out.write("ID3".toByteArray(Charsets.ISO_8859_1))
                out.write(byteArrayOf(parsed.version.toByte(), 0, 0))
                out.write(encode(body.size(), true))
                body.writeTo(out)
                RandomAccessFile(source, "r").use { input ->
                    input.seek(parsed.audioStart)
                    var left = end - parsed.audioStart
                    val buffer = ByteArray(64 * 1024)
                    while (left > 0) {
                        val read = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                        if (read < 0) throw IOException("Unexpected end of file")
                        out.write(buffer, 0, read)
                        left -= read
                    }
                }
            }
        } catch (e: IOException) {
            target.delete()
            throw e
        }
    }
}
