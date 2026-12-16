package app.nova.core.common

import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TagTest {
    private val directory: File = Files.createTempDirectory("tags").toFile()
    private val audio = ByteArray(2000) { (it % 200 + 1).toByte() }

    private fun file(name: String, bytes: ByteArray) = File(directory, name).apply { writeBytes(bytes) }

    @Test fun addsTagAndKeepsAudio() {
        val out = File(directory, "out.mp3")
        Id3.write(file("a.mp3", audio), out, Tags(title = "آهنگ", artist = "A", year = "2020", track = "3"))
        val tags = Id3.read(out)
        assertEquals("آهنگ", tags.title)
        assertEquals("A", tags.artist)
        assertEquals("2020", tags.year)
        assertEquals("3", tags.track)
        val bytes = out.readBytes()
        assertArrayEquals(audio, bytes.copyOfRange(bytes.size - audio.size, bytes.size))
    }

    @Test fun rewriteKeepsPictureAndDropsOldTrailer() {
        val trailer = "TAG".toByteArray() + ByteArray(125)
        val first = File(directory, "1.mp3")
        Id3.write(file("b.mp3", audio + trailer), first, Tags(title = "one", cover = byteArrayOf(9, 8, 7)))
        val second = File(directory, "2.mp3")
        Id3.write(first, second, Tags(title = "two"))
        assertEquals("two", Id3.read(second).title)
        assertTrue(String(second.readBytes(), Charsets.ISO_8859_1).contains("APIC"))
        assertEquals(audio.last(), second.readBytes().last())
    }

    @Test fun refusesWhatItCannotPreserve() {
        val unsynchronised = "ID3".toByteArray() + byteArrayOf(3, 0, 0x80.toByte(), 0, 0, 0, 0) + audio
        val out = File(directory, "no.mp3")
        assertThrows(IOException::class.java) { Id3.write(file("c.mp3", unsynchronised), out, Tags(title = "x")) }
        assertFalse(out.exists())
    }

    @Test fun cancelledCopyLeavesNoPartialFile() {
        val source = file("big.bin", ByteArray(600_000))
        val into = File(directory, "into").apply { mkdir() }
        assertThrows(IOException::class.java) { FileOps.copy(source, into) { false } }
        assertTrue(into.list()!!.isEmpty())
        assertTrue(source.exists())
        var total = 0L
        FileOps.copy(source, into) { total += it; true }
        assertEquals(FileOps.totalBytes(listOf(source)), total)
    }
}
