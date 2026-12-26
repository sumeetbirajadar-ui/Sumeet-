package app.sameer.camera.camera

import android.graphics.Bitmap
import android.net.Uri
import app.sameer.camera.auto.*

enum class Codec(val label: String, val mime: String) {
    HEVC("H.265", "video/hevc"), AVC("H.264", "video/avc")
}

enum class WhiteBalance(val label: String) {
    AUTO("Auto"), LOCK("Lock"), INCANDESCENT("Bulb 2700K"), FLUORESCENT("Tube 4000K"), DAYLIGHT("Sun 5500K"), CLOUDY("Cloud 6500K")
}

enum class Scope(val label: String) { OFF("Off"), HISTOGRAM("Histogram"), WAVEFORM("Waveform") }

enum class LampFix(val label: String) { AUTO("Automatic"), HZ50("Strong, 50 Hz (India)"), HZ60("Strong, 60 Hz") }

/** Choices that are kept between launches. */
data class Prefs(
    val auto: Boolean = true,
    val res: Res? = null,
    val fps: Int? = null,
    val codec: Codec = Codec.HEVC,
    val bitrate: BitrateTier = BitrateTier.HIGH,
    val hdr: Boolean = false,
    val stabilize: Boolean = true,
    val horizonLock: Boolean = false,
    val lockWbOnRecord: Boolean = true,
    /** Null means the mood follows the surroundings. Any look but NATURAL replaces the phone's own tone processing. */
    val look: Look? = Look.NATURAL,
    val grid: Boolean = true,
    val zebra: Boolean = false,
    val peaking: Boolean = false,
    val falseColor: Boolean = false,
    val scope: Scope = Scope.HISTOGRAM,
    /** Hold a film-style shutter in auto mode, on phones that allow it (Android 16 and later). */
    val filmMotion: Boolean = false,
    val volumeKey: Boolean = true,
    val crisp: Boolean = true,
    val prompter: Boolean = false,
    val lampFix: LampFix = LampFix.AUTO,
    val coach: Boolean = true,
    val countdown: Int = 0,
    val script: String = "",
    val scriptSpeed: Float = 1f,
)

data class Manual(
    val iso: Int? = null,
    val shutterNs: Long? = null,
    val focus: Float? = null,
    val ev: Int = 0,
    val wb: WhiteBalance = WhiteBalance.AUTO,
    /** -1 cool .. 1 warm, relative to what auto white balance chose. */
    val warmth: Float = 0f,
    val focusA: Float? = null,
    val focusB: Float? = null,
)

data class Lens(val id: String, val label: String, val front: Boolean)

data class PhoneLimits(
    val iso: IntRange? = null,
    val shutterNs: LongRange? = null,
    /** Closest focus in dioptres; 0 = fixed focus. */
    val nearFocus: Float = 0f,
    val evRange: IntRange = 0..0,
    val evStep: Float = 0f,
    val colorControl: Boolean = false,
    val fps: Set<Int> = emptySet(),
    val resolutions: Set<Res> = emptySet(),
    val hdr: Boolean = false,
    val shutterPriority: Boolean = false,
    val stabilization: Boolean = false,
    val torchLevels: Int = 0,
    val hasTorch: Boolean = false,
    val zoom: ClosedFloatingPointRange<Float> = 1f..1f,
)

data class Live(
    val iso: Int = 0,
    val shutterNs: Long = 0,
    val kelvin: Int? = null,
    val focus: Float = 0f,
    val histogram: IntArray? = null,
    val waveform: Bitmap? = null,
    /** Measured with the picture upright, whichever way the phone is held. */
    val face: FaceBox? = null,
    val overlay: Bitmap? = null,
    val roll: Float = 0f,
    val shot: String = "",
    val coach: LightCoach.Advice? = null,
    val hot: Boolean = false,
    val tip: Tip? = null,
)

data class CameraState(
    val prefs: Prefs = Prefs(),
    val manual: Manual = Manual(),
    val limits: PhoneLimits = PhoneLimits(),
    val live: Live = Live(),
    val plan: RecordingPlan = RecordingPlan(),
    val lenses: List<Lens> = emptyList(),
    val lens: Lens? = null,
    val zoom: Float = 1f,
    val light: LightStyle? = null,
    val lightStrength: Float = 1f,
    val effect: Effect? = null,
    val adjust: Adjust = Adjust(),
    val mood: Mood? = null,
    val autoReason: String = "",
    val shot: Shot? = null,
    val shotPlan: ShotPlan? = null,
    val shotStep: Int = 0,
    val torch: Boolean = false,
    val screenLamp: Int? = null,
    val recording: Boolean = false,
    val paused: Boolean = false,
    val countdown: Int = 0,
    val seconds: Long = 0,
    val audioLevel: Float = 0f,
    val minutesLeft: Long = 0,
    val lastClip: Uri? = null,
    val message: String? = null,
    val focusLocked: Boolean = false,
    /** How the phone is held, as a Surface.ROTATION_* value. */
    val quarter: Int = 0,
) {
    /** HDR has its own tone handling, so the automatic look steps aside for it. */
    val look get() = prefs.look ?: if (prefs.hdr && limits.hdr) Look.NATURAL else mood?.look ?: Look.REFINED
}

interface CameraActions {
    fun prefs(change: (Prefs) -> Prefs)
    fun manual(change: (Manual) -> Manual)
    fun filmShutter()
    fun record()
    fun pause()
    fun flip()
    fun lens(lens: Lens)
    fun zoom(ratio: Float, smooth: Boolean = false)
    fun focusAt(x: Float, y: Float, lock: Boolean)
    fun rackFocus()
    fun light(style: LightStyle?, strength: Float = 1f)
    fun effect(effect: Effect?)
    fun adjust(adjust: Adjust)
    fun shot(shot: Shot?)
    /** Guides through several shots, moving on after each clip. */
    fun shotPlan(plan: ShotPlan?)
    /** Acts on a request in everyday words. */
    fun ask(request: String)
    fun torch()
    fun screenLamp(kelvin: Int?)
    fun openLastClip()
    fun shareReport()
    fun dismissMessage()
}
