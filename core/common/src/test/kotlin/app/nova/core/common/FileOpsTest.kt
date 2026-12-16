package app.nova.core.common

import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileOpsTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun copyNeverOverwrites() {
        val source = temp.newFile("a.txt").apply { writeText("new") }
        val dir = temp.newFolder("d")
        File(dir, "a.txt").writeText("old")
        val copy = FileOps.copy(source, dir)
        assertEquals("a (1).txt", copy.name)
        assertEquals("old", File(dir, "a.txt").readText())
        assertEquals("new", copy.readText())
    }

    @Test fun refusesFolderIntoItself() {
        val dir = temp.newFolder("d")
        val inner = File(dir, "in").apply { mkdir() }
        assertThrows(IOException::class.java) { FileOps.copy(dir, inner) }
        assertThrows(IOException::class.java) { FileOps.move(dir, inner) }
        assertTrue(inner.exists())
    }

    @Test fun movesTreeAndKeepsSameFolderUntouched() {
        val dir = temp.newFolder("d")
        File(dir, "f").writeText("x")
        val target = temp.newFolder("t")
        assertEquals(dir, FileOps.move(dir, temp.root))
        val moved = FileOps.move(dir, target)
        assertFalse(dir.exists())
        assertEquals("x", File(moved, "f").readText())
    }

    @Test fun renameAndCreateValidateNames() {
        val a = temp.newFile("a")
        temp.newFile("b")
        assertThrows(IOException::class.java) { FileOps.rename(a, "b") }
        assertThrows(IOException::class.java) { FileOps.rename(a, "../x") }
        assertThrows(IOException::class.java) { FileOps.createFolder(temp.root, "..") }
        assertTrue(FileOps.createFolder(temp.root, "new").isDirectory)
    }
}
