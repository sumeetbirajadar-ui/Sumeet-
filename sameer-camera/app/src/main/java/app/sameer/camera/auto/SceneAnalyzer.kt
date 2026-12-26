package app.sameer.camera.auto

import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.max

/** What the pixels of one small preview frame say about the scene. */
class FrameStats(
    val meanLuma: Float,
    val crushed: Float,
    val clipped: Float,
    val histogram: IntArray,
    /** 0 = still; about 0.05 and above = clearly moving. */
    val motion: Float,
)

/** Normalised box, 0..1 in preview space. */
data class FaceBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val cx get() = (left + right) / 2
    val cy get() = (top + bottom) / 2
    val area get() = (right - left) * (bottom - top)
}

class SceneAnalyzer {
    private var previous: IntArray? = null

    fun luma(argb: IntArray): IntArray = IntArray(argb.size) {
        val p = argb[it]
        (54 * (p shr 16 and 255) + 183 * (p shr 8 and 255) + 19 * (p and 255)) shr 8
    }

    fun analyze(luma: IntArray): FrameStats {
        val hist = IntArray(BINS)
        var sum = 0L; var dark = 0; var bright = 0
        for (y in luma) {
            hist[y * BINS / 256]++
            sum += y
            if (y <= 8) dark++
            if (y >= 250) bright++
        }
        val n = max(1, luma.size)
        val mean = sum.toFloat() / n
        val prev = previous
        var motion = 0f
        if (prev != null && prev.size == luma.size) {
            // Removing the mean shift stops an exposure change from looking like movement.
            val shift = mean - prev.average().toFloat()
            var diff = 0.0
            for (i in luma.indices) diff += abs(luma[i] - prev[i] - shift)
            motion = (diff / n / 255).toFloat()
        }
        previous = luma
        return FrameStats(mean, dark.toFloat() / n, bright.toFloat() / n, hist, motion)
    }

    fun faceLuma(luma: IntArray, w: Int, h: Int, f: FaceBox): Float? {
        // The central part of the box is mostly skin; the edges are hair and background.
        val dx = (f.right - f.left) * .2f; val dy = (f.bottom - f.top) * .2f
        val x0 = ((f.left + dx) * w).toInt().coerceIn(0, w); val x1 = ((f.right - dx) * w).toInt().coerceIn(0, w)
        val y0 = ((f.top + dy) * h).toInt().coerceIn(0, h); val y1 = ((f.bottom - dy) * h).toInt().coerceIn(0, h)
        var sum = 0L; var n = 0
        for (y in y0 until y1) for (x in x0 until x1) { sum += luma[y * w + x]; n++ }
        return if (n == 0) null else sum.toFloat() / n
    }

    fun reset() { previous = null }

    companion object {
        const val BINS = 64

        /**
         * Real scene brightness (EV at ISO 100) from what auto exposure chose. The picture itself
         * can't show this, because auto exposure makes a dark room and a sunny street look alike.
         */
        fun sceneEv(aperture: Float, exposureNs: Long, iso: Int): Float =
            log2(aperture * aperture / (exposureNs / 1e9f)) - log2(iso / 100f)
    }
}
