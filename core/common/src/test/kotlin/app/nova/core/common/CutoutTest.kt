package app.nova.core.common

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class CutoutTest {
    private val w = 0xFFFFFFFF.toInt()
    private val k = 0xFF000000.toInt()
    private val near = 0xFFF0F0F0.toInt()

    @Test fun erasesOnlyTheConnectedRegion() {
        val pixels = intArrayOf(w, k, w, near, k, w, w, k, w)
        Cutout.erase(pixels, 3, 3, 0, 0, 20)
        assertArrayEquals(intArrayOf(0, k, w, 0, k, w, 0, k, w), pixels)
    }

    @Test fun toleranceZeroKeepsSimilarColoursAndIgnoresOutside() {
        val pixels = intArrayOf(w, near)
        Cutout.erase(pixels, 2, 1, 5, 0, 0)
        assertArrayEquals(intArrayOf(w, near), pixels)
        Cutout.erase(pixels, 2, 1, 0, 0, 0)
        assertArrayEquals(intArrayOf(0, near), pixels)
    }
}
