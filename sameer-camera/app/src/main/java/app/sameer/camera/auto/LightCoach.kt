package app.sameer.camera.auto

import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.math.max

/** Reads how real light falls on a face and says what to move. */
object LightCoach {
    data class Advice(val pattern: String, val tip: String, val good: Boolean)

    fun read(luma: IntArray, w: Int, h: Int, f: FaceBox, analyzer: SceneAnalyzer): Advice? {
        val left = analyzer.faceLuma(luma, w, h, FaceBox(f.left, f.top, f.cx, f.bottom)) ?: return null
        val right = analyzer.faceLuma(luma, w, h, FaceBox(f.cx, f.top, f.right, f.bottom)) ?: return null
        return advise(left, right, background(luma, w, h, f))
    }

    /** Brightness values are gamma encoded (0..255); differences are compared in stops. */
    fun advise(left: Float, right: Float, background: Float): Advice {
        val face = (left + right) / 2
        val side = abs(stops(left) - stops(right))
        val dark = if (left < right) "left" else "right"
        val behind = stops(background) - stops(face)
        return when {
            behind > 1.3f -> Advice("Backlit", "The light is behind you. Turn to face it, or lift the exposure.", false)
            face < 60f -> Advice("Too dark", "Move closer to a window or lamp.", false)
            side < .25f -> Advice("Flat light", "For more depth, move the light to one side, a little above eye level.", true)
            side < 1.1f -> Advice("Soft side light", "Natural depth. This suits talking to camera.", true)
            side < 2.2f -> Advice("Dramatic side light", "Film look. To soften it, put something white on the $dark side of the frame.", true)
            else -> Advice("Split light", "Half the face is in shadow. Bring the light 45° towards the front to open it up.", false)
        }
    }

    private fun stops(y: Float) = 2.2f * log2(max(y, 4f) / 255f)

    private fun background(luma: IntArray, w: Int, h: Int, f: FaceBox): Float {
        // Skip the face and a margin for hair, plus everything under it, which is mostly the body.
        val mx = (f.right - f.left) * .4f; val my = (f.bottom - f.top) * .4f
        var sum = 0L; var n = 0
        for (y in 0 until h) for (x in 0 until w) {
            val u = (x + .5f) / w; val v = (y + .5f) / h
            if (v > f.bottom || (u > f.left - mx && u < f.right + mx && v > f.top - my)) continue
            sum += luma[y * w + x]; n++
        }
        return if (n == 0) 0f else sum.toFloat() / n
    }
}

/** Names the shot from the phone's tilt and the size of the face. */
object ShotGuide {
    /** [pitch] in degrees: 0 = upright, positive = lens pointing up. [roll]: 0 = level. */
    fun angle(pitch: Float, roll: Float): String = when {
        pitch < -65 -> "Bird's eye"
        pitch > 60 -> "Worm's eye"
        abs(roll) in 12f..35f -> "Dutch angle"
        pitch < -18 -> "High angle"
        pitch > 15 -> "Low angle"
        else -> "Eye level"
    }

    fun size(face: FaceBox?): String? {
        val h = face?.let { it.bottom - it.top } ?: return null
        return when {
            h > .55f -> "Extreme close-up"
            h > .28f -> "Close-up"
            h > .14f -> "Medium shot"
            h > .075f -> "Full body"
            else -> "Wide shot"
        }
    }
}

object Film {
    /**
     * Shutter for natural motion blur: about half of each frame (the 180 degree rule), moved to the
     * nearest speed that doesn't flicker under lamps on [mainsHz] power. 1/50 s in India, not 1/60.
     */
    fun shutterNs(fps: Int, mainsHz: Int = 50): Long {
        val flashes = 2 * mainsHz // lamps pulse twice per mains cycle
        val pulses = (flashes / (2f * fps)).roundToInt().coerceAtLeast(1)
        return 1_000_000_000L * pulses / flashes
    }

    /** True when motion will look natural, neither choppy nor smeared. */
    fun natural(shutterNs: Long, fps: Int): Boolean = shutterNs * fps / 1e9 in .35..0.75

    /**
     * Whether auto mode should hold the film shutter. That fixes how much light comes in, so ISO has
     * to do the rest: in strong sun ISO can't go low enough, and in the dark it gets noisy.
     */
    fun hold(held: Boolean, isoWanted: Int, isoMin: Int): Boolean =
        if (held) isoWanted in (isoMin * 1.05f).toInt() + 1..3200 else isoWanted in (isoMin * 1.5f).toInt()..1600

    /** ISO that keeps the current brightness when the shutter changes. */
    fun isoFor(currentIso: Int, currentNs: Long, targetNs: Long): Int =
        (currentIso.toDouble() * currentNs / targetNs).roundToInt()

    /** Strength of ND filter needed when even the lowest ISO is too bright. Null if none is needed. */
    fun ndNeeded(isoWanted: Int, isoMin: Int): String? {
        val stops = log2(isoMin.toFloat() / max(1, isoWanted))
        if (stops < .7f) return null
        return "ND" + (1 shl stops.roundToInt().coerceIn(1, 10))
    }
}

/** Colour of a lamp at [kelvin], for the screen light. 0..1 per channel. */
fun kelvinToRgb(kelvin: Int): Rgb {
    val t = kelvin.coerceIn(1500, 10000) / 100.0
    val r = if (t <= 66) 255.0 else 329.7 * Math.pow(t - 60, -.1332)
    val g = if (t <= 66) 99.47 * Math.log(t) - 161.12 else 288.12 * Math.pow(t - 60, -.0755)
    val b = if (t >= 66) 255.0 else if (t <= 19) 0.0 else 138.52 * Math.log(t - 10) - 305.04
    fun n(v: Double) = (v / 255).coerceIn(0.0, 1.0).toFloat()
    return Rgb(n(r), n(g), n(b))
}
