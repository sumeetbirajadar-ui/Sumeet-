package app.sameer.camera.auto

import kotlin.math.ln

data class Mood(val look: Look, val light: LightStyle?, val reason: String)

data class MoodInput(
    val sceneEv: Float?,
    /** Approximate colour temperature of the light. */
    val kelvin: Int?,
    val stats: FrameStats,
    /** Average colourfulness of the frame, 0..1. */
    val colorfulness: Float,
    val hasFace: Boolean,
)

/** Reads the surroundings and picks a mood. A new mood must win [HOLD] readings in a row. */
class MoodReader {
    private var current: Mood? = null
    private var pending: Look? = null
    private var votes = 0

    fun update(i: MoodInput): Mood {
        val next = read(i)
        val now = current
        if (now == null || next.look == now.look) { current = next; votes = 0; pending = null; return next }
        if (next.look == pending) votes++ else { pending = next.look; votes = 1 }
        if (votes >= HOLD) { current = next; votes = 0; pending = null; return next }
        return now
    }

    fun reset() { current = null; pending = null; votes = 0 }

    companion object {
        const val HOLD = 8

        fun read(i: MoodInput): Mood {
            val ev = i.sceneEv ?: 7f
            val k = i.kelvin ?: 5000
            val contrasty = i.stats.crushed > .12f
            return when {
                ev < 5f && i.colorfulness > .38f -> Mood(Look.NEON, LightStyle.GELS, "Colourful lights at night")
                ev < 5f && k < 3800 -> Mood(Look.COZY, LightStyle.CANDLE, "Dim, warm light")
                ev < 5f -> Mood(Look.MOONLIT, LightStyle.MOONLIGHT, "Dim, cool light")
                ev in 7f..13f && k < 4300 -> Mood(Look.GOLDEN, LightStyle.GOLDEN_HOUR, "Low, warm sun")
                ev < 9f && k < 3600 -> Mood(Look.COZY, LightStyle.WINDOW, "Warm lamps")
                contrasty -> Mood(Look.CINEMATIC, if (i.hasFace) LightStyle.LOW_KEY else null, "Deep shadows")
                i.stats.meanLuma > 135f && i.stats.crushed < .02f -> Mood(Look.CLEAN, LightStyle.HIGH_KEY, "Bright, even light")
                else -> Mood(Look.REFINED, null, "Balanced light")
            }
        }

        /**
         * Rough light colour from auto white balance. Warm light makes the camera turn blue up and
         * red down. Sensors differ, so this is good enough to sort warm from cool, not to measure.
         */
        fun kelvin(redGain: Float, blueGain: Float): Int? {
            if (redGain <= 0 || blueGain <= 0) return null
            val r = ln(redGain / blueGain)
            val warm = ln(.5f); val day = ln(1.2f)
            return (2700 + (r - warm) / (day - warm) * (5500 - 2700)).toInt().coerceIn(2000, 9000)
        }

        /** Mean of max-min per pixel, 0..1. */
        fun colorfulness(argb: IntArray): Float {
            if (argb.isEmpty()) return 0f
            var sum = 0L
            for (p in argb) {
                val r = p shr 16 and 255; val g = p shr 8 and 255; val b = p and 255
                sum += maxOf(r, g, b) - minOf(r, g, b)
            }
            return sum.toFloat() / argb.size / 255
        }
    }
}
