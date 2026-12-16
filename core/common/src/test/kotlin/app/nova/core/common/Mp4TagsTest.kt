package app.nova.core.common

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Test

class Mp4TagsTest {
    @Test fun missingFileFormatIsRefused() {
        val file = Files.createTempFile("x", ".m4a").toFile().apply { writeText("not an mp4 file at all") }
        try {
            Mp4Tags.read(file)
            error("should fail")
        } catch (e: java.io.IOException) {
            assertEquals(false, file.length() == 0L)
        }
    }
}
