package app.nova.core.common

/**
 * Removes a plain background: starting at a tapped pixel, every connected pixel whose colour is
 * close to that starting colour becomes transparent. Works on ARGB pixels in row order.
 */
object Cutout {
    fun erase(pixels: IntArray, width: Int, height: Int, x: Int, y: Int, tolerance: Int) {
        require(width > 0 && height > 0 && pixels.size == width * height)
        if (x !in 0 until width || y !in 0 until height) return
        val first = y * width + x
        val seed = pixels[first]
        if (seed ushr 24 == 0) return
        fun matches(colour: Int): Boolean {
            if (colour ushr 24 == 0) return false
            for (shift in intArrayOf(16, 8, 0)) {
                if (kotlin.math.abs(((colour shr shift) and 0xFF) - ((seed shr shift) and 0xFF)) > tolerance) return false
            }
            return true
        }
        val stack = IntArray(pixels.size)
        val queued = BooleanArray(pixels.size)
        var size = 0
        fun push(index: Int) {
            if (!queued[index] && matches(pixels[index])) {
                queued[index] = true
                stack[size++] = index
            }
        }
        push(first)
        while (size > 0) {
            val index = stack[--size]
            pixels[index] = 0
            val column = index % width
            if (column > 0) push(index - 1)
            if (column < width - 1) push(index + 1)
            if (index >= width) push(index - width)
            if (index < pixels.size - width) push(index + width)
        }
    }
}
