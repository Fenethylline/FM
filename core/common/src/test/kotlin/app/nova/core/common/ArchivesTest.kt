package app.nova.core.common

import java.io.File
import java.nio.file.Files
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class ArchivesTest {
    private fun folder() = Files.createTempDirectory("arc").toFile()

    private fun zip(directory: File, vararg names: String) = directory.resolve("a.zip").apply {
        ZipOutputStream(outputStream()).use { out ->
            names.forEach {
                out.putNextEntry(ZipEntry(it))
                out.write("data".toByteArray())
                out.closeEntry()
            }
        }
    }

    @Test fun extractsOnlyTheSelection() {
        val directory = folder()
        val archive = zip(directory, "a.txt", "sub/b.txt", "c.txt")
        val out = Archives.extract(archive, directory, "out", setOf("sub/"), 1000)
        assertEquals("data", out.resolve("sub/b.txt").readText())
        assertFalse(out.resolve("a.txt").exists())
        assertEquals(3, Archives.info(archive).files)
    }

    @Test fun rejectsEscapingAndOversizedEntriesWithoutLeftovers() {
        val directory = folder()
        val unsafe = zip(directory, "../evil.txt")
        assertThrows(java.io.IOException::class.java) { Archives.extract(unsafe, directory, "out", null, 1000) }
        assertFalse(directory.resolve("evil.txt").exists())
        assertFalse(directory.resolve("out").exists())
        unsafe.delete()
        assertThrows(java.io.IOException::class.java) { Archives.extract(zip(directory, "big"), directory, "out", null, 2) }
        assertFalse(directory.resolve("out").exists())
    }

    @Test fun unpacksPlainGzip() {
        val directory = folder()
        val file = directory.resolve("note.txt.gz")
        GZIPOutputStream(file.outputStream()).use { it.write("hello".toByteArray()) }
        val out = Archives.extract(file, directory, maxBytes = 100)
        assertEquals("hello", out.resolve("note.txt").readText())
    }

    @Test fun findsEmptyFolders() {
        val directory = folder()
        directory.resolve("empty").mkdir()
        directory.resolve("full/inner").mkdirs()
        directory.resolve("full/x").writeText("1")
        assertEquals(setOf("empty", "inner"), emptyFolders(directory).map { it.name }.toSet())
    }
}
