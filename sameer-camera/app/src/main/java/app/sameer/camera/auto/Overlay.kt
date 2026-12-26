package app.sameer.camera.auto

import kotlin.math.abs

/** Exposure and focus aids drawn over the preview only. They are never recorded. */
object Overlay {
    /** ARGB pixels to draw over the preview, or null when every aid is off. */
    fun render(luma: IntArray, w: Int, h: Int, zebra: Boolean, peaking: Boolean, falseColor: Boolean): IntArray? {
        if (!zebra && !peaking && !falseColor) return null
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val v = luma[i]
            if (falseColor) out[i] = falseColor(v)
            if (peaking && x in 1 until w - 1 && y in 1 until h - 1) {
                val gx = luma[i + 1] - luma[i - 1]; val gy = luma[i + w] - luma[i - w]
                if (abs(gx) + abs(gy) > 70) out[i] = 0xFF00E5FF.toInt()
            }
            // Stripes at 95% and above: detail there is close to lost.
            if (zebra && v >= 242 && (x + y) / 3 % 2 == 0) out[i] = 0xCCFF2D2D.toInt()
        }
        return out
    }

    /** Brightness of each picture column, as [w] x [rows] pixels with white at the top. */
    fun waveform(luma: IntArray, w: Int, h: Int, rows: Int = 64): IntArray {
        val hits = IntArray(w * rows)
        for (y in 0 until h) for (x in 0 until w) hits[(rows - 1 - luma[y * w + x] * rows / 256) * w + x]++
        return IntArray(w * rows) { i ->
            if (hits[i] == 0) 0 else (minOf(255, 70 + hits[i] * 1500 / h) shl 24) or 0xF2D27A
        }
    }

    private fun falseColor(v: Int): Int = when (v * 100 / 255) {
        in 0..4 -> 0xE6702CB8.toInt()     // crushed
        in 5..14 -> 0xE62F55D4.toInt()    // very dark
        in 15..37 -> 0xE6505050.toInt()
        in 38..46 -> 0xE63BAF4A.toInt()   // middle grey
        in 47..54 -> 0xE6808080.toInt()
        in 55..69 -> 0xE6F29BB5.toInt()   // well-lit skin
        in 70..88 -> 0xE6BDBDBD.toInt()
        in 89..95 -> 0xE6F5D13B.toInt()   // nearly clipped
        else -> 0xE6E53027.toInt()        // clipped
    }
}
