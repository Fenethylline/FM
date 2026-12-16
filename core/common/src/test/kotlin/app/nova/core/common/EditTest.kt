package app.nova.core.common

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Test

class EditTest {
    @Test fun stampsAndMovesToNextLine() {
        val (first, cursor) = stampLine("one\ntwo", 1, 61_230)
        assertEquals("[01:01.23]one\ntwo", first)
        val (second, _) = stampLine(first, cursor, 62_000)
        assertEquals("[01:01.23]one\n[01:02.00]two", second)
        assertEquals(listOf("one", "two"), Lrc.parse(second).map { it.text })
    }

    @Test fun replacesAnExistingTime() {
        assertEquals("[00:05.00]a", stampLine("[00:01.00]a", 0, 5_000).first)
        assertEquals("[00:00.00]", stampLine("", 0, 0).first)
    }

    @Test fun listsZipWithoutExtracting() {
        val directory = Files.createTempDirectory("zip").toFile()
        val file = directory.resolve("a.txt").apply { writeText("hello") }
        val zip = Zips.zip(listOf(file), directory, "a.zip")
        assertEquals(listOf(Zips.Entry("a.txt", 5, false)), Zips.list(zip))
    }
}
