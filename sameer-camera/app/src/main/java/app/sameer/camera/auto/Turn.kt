package app.sameer.camera.auto

/**
 * The screen stays portrait while the phone may be held sideways, so what the user sees as "up"
 * can be any side of the screen. Quarters follow Android's Surface.ROTATION_* values:
 * 1 = phone turned anticlockwise, 3 = clockwise. Positions are 0..1 with y pointing down.
 */
object Turn {
    /** Screen position to upright position. */
    fun upright(x: Float, y: Float, quarter: Int): Pair<Float, Float> = when (quarter) {
        1 -> y to 1 - x
        2 -> 1 - x to 1 - y
        3 -> 1 - y to x
        else -> x to y
    }

    /** Upright position to screen position. */
    fun screen(u: Float, v: Float, quarter: Int): Pair<Float, Float> = upright(u, v, (4 - quarter) % 4)

    /** Clockwise degrees that make a screen image upright. */
    fun degrees(quarter: Int): Int = (4 - quarter) % 4 * 90

    /** Turns row-by-row pixels of a w x h screen image upright. Width and height swap for 1 and 3. */
    fun pixels(a: IntArray, w: Int, h: Int, quarter: Int): IntArray {
        if (quarter == 0) return a
        val (uw, uh) = if (quarter == 2) w to h else h to w
        return IntArray(a.size) { i ->
            val (x, y) = screen((i % uw + .5f) / uw, (i / uw + .5f) / uh, quarter)
            a[(y * h).toInt().coerceIn(0, h - 1) * w + (x * w).toInt().coerceIn(0, w - 1)]
        }
    }
}
