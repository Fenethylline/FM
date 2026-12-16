package app.nova.core.common

import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArchiveTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun trashRoundTripDoesNotOverwrite() {
        val dir = temp.newFolder("d")
        val file = File(dir, "a.txt").apply { writeText("one") }
        val trash = Trash(temp.newFolder("trash"))
        trash.put(file)
        assertFalse(file.exists())
        file.writeText("two")
        trash.restore(trash.list().single())
        assertEquals("two", file.readText())
        assertEquals("one", File(dir, "a (1).txt").readText())
        assertTrue(trash.list().isEmpty())
    }

    @Test fun trashRefusesItsOwnParent() {
        val dir = temp.newFolder("d")
        val trash = Trash(File(dir, "t"))
        assertThrows(IOException::class.java) { trash.put(dir) }
    }

    @Test fun zipRoundTrip() {
        val folder = temp.newFolder("src")
        File(folder, "x").writeText("hello")
        File(folder, "empty").mkdir()
        val archive = Zips.zip(listOf(folder), temp.root, "a.zip")
        val out = Zips.unzip(archive, temp.root)
        assertEquals("hello", File(out, "src/x").readText())
        assertTrue(File(out, "src/empty").isDirectory)
    }

    @Test fun rejectsEscapingEntries() {
        val archive = temp.newFile("bad.zip")
        ZipOutputStream(archive.outputStream()).use { it.putNextEntry(ZipEntry("../evil")); it.write(1) }
        assertThrows(IOException::class.java) { Zips.unzip(archive, temp.root) }
        assertFalse(File(temp.root, "evil").exists())
        assertFalse(File(temp.root, "bad").exists())
    }
}
