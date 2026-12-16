package app.nova.core.common

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FlacTest {
    private val audio = ByteArray(300) { it.toByte() }

    private fun sample() = ByteArrayOutputStream().also { bytes ->
        DataOutputStream(bytes).apply {
            writeBytes("fLaC")
            writeInt((0x80 shl 24) or 34) // a lone STREAMINFO block
            write(ByteArray(34))
            write(audio)
        }
    }.toByteArray()

    @Test fun writesAndReadsBackWithoutTouchingAudio() {
        val directory = Files.createTempDirectory("flac").toFile()
        val source = directory.resolve("a.flac").apply { writeBytes(sample()) }
        val first = directory.resolve("b.flac")
        Flac.write(source, first, Tags("آهنگ", "Artist", "Album", "2026", "Pop", "3", byteArrayOf(1, 2, 3)))
        val second = directory.resolve("c.flac")
        Flac.write(first, second, Tags(title = "New"))
        val tags = Flac.read(second)
        assertEquals("New", tags.title)
        assertEquals("", tags.artist)
        val bytes = second.readBytes()
        assertArrayEquals(audio, bytes.copyOfRange(bytes.size - audio.size, bytes.size))
        assertEquals("آهنگ", Flac.read(first).title)
    }

    @Test fun refusesOtherFiles() {
        val file = Files.createTempFile("x", ".flac").toFile().apply { writeText("ID3 not flac") }
        assertThrows(java.io.IOException::class.java) { Flac.read(file) }
    }
}
