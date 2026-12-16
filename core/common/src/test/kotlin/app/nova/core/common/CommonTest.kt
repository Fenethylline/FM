package app.nova.core.common

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommonTest {
    @Test fun parsesAndPrintsHex() {
        assertEquals(0x1A2B3C, ColorMath.parseHex(" #1a2b3c "))
        assertEquals("#00000F", ColorMath.toHex(15))
        assertNull(ColorMath.parseHex("#12345"))
        assertNull(ColorMath.parseHex("red"))
    }

    @Test fun contrastMatchesWcagExtremes() {
        assertEquals(21.0, ColorMath.contrast(0x000000, 0xFFFFFF), 0.001)
        assertEquals(1.0, ColorMath.contrast(0x777777, 0x777777), 0.001)
    }

    @Test fun foregroundIsReadableOnAnyBackground() {
        for (r in 0..255 step 15) for (g in 0..255 step 15) for (b in 0..255 step 15) {
            val bg = (r shl 16) or (g shl 8) or b
            assertTrue(ColorMath.contrast(bg, ColorMath.onColor(bg)) >= 4.5)
        }
    }

    @Test fun mixesColours() {
        assertEquals(0x000000, ColorMath.mix(0x000000, 0xFFFFFF, 0f))
        assertEquals(0xFFFFFF, ColorMath.mix(0x000000, 0xFFFFFF, 2f))
        assertEquals(0x808080, ColorMath.mix(0x000000, 0xFFFFFF, 0.5f))
    }

    @Test fun formatsBytes() {
        assertEquals(ByteSize("0", ByteUnit.B), formatBytes(0, Locale.US))
        assertEquals(ByteSize("1.5", ByteUnit.KB), formatBytes(1500, Locale.US))
        assertEquals(ByteSize("1", ByteUnit.MB), formatBytes(999_999, Locale.US))
        assertEquals(ByteSize("128", ByteUnit.GB), formatBytes(128_000_000_000, Locale.US))
    }

    @Test fun sortsFoldersFirstAndNumbersNaturally() {
        val files = listOf(
            FileEntry("track10.mp3", false, 5, 1),
            FileEntry("track2.mp3", false, 9, 2),
            FileEntry("Zeta", true, 0, 0),
        )
        assertEquals(listOf("Zeta", "track2.mp3", "track10.mp3"), files.sortedFor(SortKey.NAME).map { it.name })
        assertEquals(listOf("Zeta", "track2.mp3", "track10.mp3"), files.sortedFor(SortKey.SIZE, false).map { it.name })
    }
}
