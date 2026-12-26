package app.sameer.camera.auto

import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Mains lamps pulse twice per cycle: 100 times a second on 50 Hz power. The picture flickers
 * unless the shutter stays open for a whole number of pulses, so every frame gets equal light.
 */
object Lamps {
    fun pulseNs(hz: Int): Long = 1_000_000_000L / (2 * hz)

    fun safe(shutterNs: Long, hz: Int): Boolean {
        val pulses = shutterNs.toFloat() / pulseNs(hz)
        val whole = pulses.roundToInt()
        return whole >= 1 && abs(pulses - whole) < .05f
    }

    private val sixty = setOf("US", "CA", "MX", "BR", "CO", "VE", "PH", "KR", "TW", "SA", "PE", "EC", "CR", "PA", "DO", "GT", "HN", "NI", "SV", "CU", "PR")

    /** [countries] in order of trust. Where the phone is matters; its language doesn't. */
    fun hz(countries: List<String?>): Int = if (countries.firstOrNull { !it.isNullOrBlank() }?.uppercase() in sixty) 60 else 50
}

/**
 * Automatic exposure for lamp light. It only uses flicker-free shutter speeds and follows brightness
 * with ISO, in steps small enough not to be seen. It takes over from the phone's own automatic
 * exposure, starting at the same brightness.
 */
class SteadyLight {
    data class Setting(val shutterNs: Long, val iso: Int)

    var setting: Setting? = null; private set
    private var unsafe = 0
    private var target = 0f
    private var style: Any? = null
    private var settle = 0

    /** Decides whether to take over. [strong] doesn't wait for evidence that the phone gets it wrong. */
    fun consider(sceneEv: Float?, shutterNs: Long, iso: Int, meanLuma: Float, isoRange: IntRange, fps: Int, hz: Int, strong: Boolean) {
        if (setting != null || sceneEv == null || shutterNs <= 0 || iso <= 0 || sceneEv > ENTER_EV) { unsafe = 0; return }
        unsafe = if (Lamps.safe(shutterNs, hz)) 0 else unsafe + 1
        if (!strong && unsafe < 3) return
        target = meanLuma.coerceIn(55f, 125f)
        settle = 0; style = null
        setting = split(iso.toDouble() * shutterNs, isoRange, fps, hz, null)
    }

    /**
     * One step towards the right brightness. [styleKey] identifies drawn lights and effects, or is null
     * when there are none: they change the preview, so brightness is then held to what it was.
     */
    fun update(meanLuma: Float, faceLuma: Float?, clipped: Float, styleKey: Any?, evBias: Float, maxStep: Float, isoRange: IntRange, fps: Int, hz: Int): Setting? {
        val now = setting ?: return null
        if (styleKey != style) { style = styleKey; settle = 4 }
        if (settle > 0) { if (--settle == 0) target = if (styleKey != null) meanLuma.coerceAtLeast(4f) else target.coerceIn(55f, 125f); return now }

        if (styleKey == null && now.iso < 800) target += (100f - target) * .02f
        val want = when {
            styleKey != null -> stops(target, meanLuma)
            faceLuma != null && faceLuma < 95f && clipped < .15f -> stops(110f, faceLuma)
            faceLuma != null && faceLuma > 185f -> stops(170f, faceLuma)
            faceLuma != null -> 0f
            else -> stops(target, meanLuma)
        } + if (styleKey == null && faceLuma == null) evBias else 0f
        val total = now.iso.toDouble() * now.shutterNs
        val step = if (abs(want) < .22f) 0f else (want * .35f).coerceIn(-maxStep, maxStep)
        val next = total * 2.0.pow(step.toDouble())
        // In strong light even the shortest safe shutter is too bright. Lamps no longer matter there.
        if (next / Lamps.pulseNs(hz) < isoRange.first * .9) { release(); return null }
        return split(next, isoRange, fps, hz, now.shutterNs).also { setting = it }
    }

    fun release() { setting = null; unsafe = 0 }

    private fun split(total: Double, range: IntRange, fps: Int, hz: Int, current: Long?): Setting {
        val pulse = Lamps.pulseNs(hz)
        val most = (1_000_000_000L / fps / pulse).toInt().coerceAtLeast(1)
        fun iso(n: Int) = total / (n * pulse)
        // Shorter is sharper, longer is cleaner. Keep the current one while its ISO is reasonable.
        val kept = current?.let { (it.toDouble() / pulse).roundToInt() }?.takeIf { it <= most && iso(it) in range.first * 1.0..(if (it == 1) 700.0 else 4200.0) }
        val n = kept ?: (1..most).firstOrNull { iso(it) <= if (it == 1) 500.0 else 3200.0 } ?: most
        return Setting(n * pulse, iso(n).roundToInt().coerceIn(range))
    }

    private fun stops(to: Float, from: Float) = 2.2f * log2(to / from.coerceAtLeast(4f))

    private companion object { const val ENTER_EV = 8.3f }
}
