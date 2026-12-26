package app.sameer.camera.auto

import kotlin.math.abs

enum class Light { NIGHT, INDOOR, DAYLIGHT }

data class Capabilities(
    val resolutions: Set<Res>,
    val fps60: Boolean,
    val hdr: Boolean,
    val stabilization: Boolean,
    val lowLightBoost: Boolean,
)

data class SceneInput(
    val sceneEv: Float?,
    val stats: FrameStats,
    val faceLuma: Float?,
    /** Heat level where the phone starts throttling hard. */
    val hot: Boolean,
    val allowHdr: Boolean,
)

data class Decision(val plan: RecordingPlan, val lowLightBoost: Boolean, val light: Light, val reason: String)

/**
 * Chooses recording settings from the scene. Changing a plan restarts the preview, so a new plan
 * has to win [HOLD] times in a row before it is returned.
 */
class AutoDirector {
    private var light: Light? = null
    private var motion = 0f
    private var fast = false
    private var contrasty = false
    private var current: Decision? = null
    private var pending: RecordingPlan? = null
    private var votes = 0

    fun update(input: SceneInput, caps: Capabilities): Decision {
        light = classify(input.sceneEv, light)
        motion = motion * .7f + input.stats.motion * .3f
        fast = if (fast) motion > .035f else motion > .055f
        val c = input.stats
        contrasty = if (contrasty) c.clipped > .01f && c.crushed > .02f else c.clipped > .03f && c.crushed > .05f

        val next = decide(input, caps)
        val now = current
        if (now == null || next.plan == now.plan) { votes = 0; pending = null; current = next; return next }
        if (next.plan == pending) votes++ else { pending = next.plan; votes = 1 }
        if (votes >= HOLD) { current = next; votes = 0; pending = null; return next }
        return now
    }

    private fun decide(i: SceneInput, caps: Capabilities): Decision {
        val l = light ?: Light.INDOOR
        val best = caps.resolutions.minByOrNull { it.ordinal } ?: Res.HD
        val res = if (i.hot && Res.FHD in caps.resolutions && best == Res.UHD) Res.FHD else best
        // 60 fps halves the light each frame gets, so it only pays off in daylight.
        val sixty = l == Light.DAYLIGHT && fast && caps.fps60 && !i.hot
        val hdr = i.allowHdr && caps.hdr && contrasty && l != Light.NIGHT
        val boost = l == Light.NIGHT && caps.lowLightBoost
        // 24 fps would gather more light in the dark, but also smear movement more.
        val fps = if (sixty) 60 else 30
        val reason = when {
            i.hot -> "Phone is hot. Using ${res.label} so recording doesn't stop."
            boost -> "Dark scene. Low-light boost is on."
            l == Light.NIGHT -> "Dark scene. Add a lamp for a sharper picture."
            sixty -> "Fast movement in good light. 60 fps for smooth motion."
            hdr -> "Bright and dark areas together. HDR is on."
            i.faceLuma != null -> "Exposing for the face."
            l == Light.INDOOR -> "Indoor light. 30 fps keeps noise down."
            else -> "Good light. Full ${res.label} detail."
        }
        return Decision(RecordingPlan(res, fps, hdr, caps.stabilization), boost, l, reason)
    }

    fun reset() { light = null; motion = 0f; fast = false; contrasty = false; current = null; pending = null; votes = 0 }

    companion object {
        const val HOLD = 6
        private const val NIGHT_EV = 3.5f
        private const val DAY_EV = 9f
        private const val MARGIN = .7f

        fun classify(ev: Float?, last: Light?): Light {
            if (ev == null) return last ?: Light.INDOOR
            val night = NIGHT_EV + if (last == Light.NIGHT) MARGIN else 0f
            val day = DAY_EV - if (last == Light.DAYLIGHT) MARGIN else 0f
            return if (ev < night) Light.NIGHT else if (ev >= day) Light.DAYLIGHT else Light.INDOOR
        }
    }
}

/**
 * Nudges exposure compensation one step at a time so faces are properly lit and highlights keep
 * their detail. The wide dead zone stops visible brightness pumping during a clip.
 */
object ExposureAssist {
    fun next(index: Int, range: IntRange, stepEv: Float, stats: FrameStats, faceLuma: Float?): Int {
        if (range.first == range.last || stepEv <= 0f) return 0
        // Beyond +/-1 EV, noise or a grey picture costs more than the correction gains.
        val limit = (1f / stepEv).toInt().coerceAtLeast(1)
        val lo = maxOf(range.first, -limit); val hi = minOf(range.last, limit)
        val want = when {
            faceLuma != null && faceLuma < 95f && stats.clipped < .15f -> 1
            faceLuma != null && faceLuma > 185f -> -1
            faceLuma == null && stats.clipped > .06f -> -1
            // With nothing pulling on exposure, drift back towards neutral.
            faceLuma == null && index < 0 && stats.clipped < .01f -> 1
            faceLuma == null && index > 0 -> -1
            else -> 0
        }
        return (index + want).coerceIn(lo, hi)
    }

    fun moved(a: FaceBox?, b: FaceBox): Boolean =
        a == null || abs(a.cx - b.cx) > .12f || abs(a.cy - b.cy) > .12f
}
