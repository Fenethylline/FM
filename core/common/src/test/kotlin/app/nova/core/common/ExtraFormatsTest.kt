package app.nova.core.common

import java.nio.file.Files
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtraFormatsTest {
    private fun folder() = Files.createTempDirectory("extra").toFile()

    @Test fun unpacksBzip2() {
        val directory = folder()
        val file = directory.resolve("note.txt.bz2")
        BZip2CompressorOutputStream(file.outputStream()).use { it.write("hello".toByteArray()) }
        assertTrue(ExtraFormats.supports(file))
        val out = Archives.extractFrom(ExtraFormats.walker(file), directory, Archives.baseName(file), null, 1000)
        assertEquals("hello", out.resolve("note.txt").readText())
    }

    @Test fun sevenZipRoundTripKeepsNestedFolders() {
        // The XZ library is not part of this offline test setup; the app build supplies it.
        try {
            Class.forName("org.tukaani.xz.FilterOptions")
        } catch (e: ClassNotFoundException) {
            return
        }
        val directory = folder()
        val source = directory.resolve("src").apply { mkdirs() }
        source.resolve("a.txt").writeText("one")
        source.resolve("sub").mkdirs()
        source.resolve("sub/b.txt").writeText("two")
        val archive = ExtraFormats.create7z(listOf(source), directory, "x.7z", store = true)
        assertTrue(!ExtraFormats.needsPassword(archive))
        val info = Archives.infoFrom(ExtraFormats.walker(archive), false)
        assertEquals(2, info.files)
        val out = Archives.extractFrom(ExtraFormats.walker(archive), directory, "out", null, 1000)
        assertEquals("two", out.resolve("src/sub/b.txt").readText())
    }
}
