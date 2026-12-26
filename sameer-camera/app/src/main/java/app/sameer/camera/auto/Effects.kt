package app.sameer.camera.auto

/** Creative effects drawn live by light.frag, which selects them by position in this list. */
enum class Effect(val label: String) {
    MONO("Black and white"), FADED("Faded film"), GLOW("Dream glow"), LEAK("Light leak"), TEAL_ORANGE("Teal and orange"),
    OLD_FILM("Old film"), VHS("VHS tape"), GLITCH("Glitch"), PRISM("Prism"), MIRROR("Mirror"), KALEIDO("Kaleidoscope"),
    TILT_BLUR("Tilt blur"), MOSAIC("Mosaic"), BARS("Cinema bars"),
}

/** The adjustments people know from photo and video editors. Zero changes nothing. */
data class Adjust(
    val exposure: Float = 0f, val contrast: Float = 0f, val highlights: Float = 0f, val shadows: Float = 0f,
    val warmth: Float = 0f, val tint: Float = 0f, val vibrance: Float = 0f, val saturation: Float = 0f,
    val clarity: Float = 0f, val dehaze: Float = 0f, val vignette: Float = 0f, val grain: Float = 0f, val skin: Float = 0f,
) {
    operator fun get(k: Kind) = when (k) {
        Kind.SKIN -> skin; Kind.EXPOSURE -> exposure; Kind.CONTRAST -> contrast; Kind.HIGHLIGHTS -> highlights; Kind.SHADOWS -> shadows
        Kind.WARMTH -> warmth; Kind.TINT -> tint; Kind.VIBRANCE -> vibrance; Kind.SATURATION -> saturation
        Kind.CLARITY -> clarity; Kind.DEHAZE -> dehaze; Kind.VIGNETTE -> vignette; Kind.GRAIN -> grain
    }

    fun with(k: Kind, value: Float): Adjust {
        val v = value.coerceIn(if (k.twoWay) -1f else 0f, 1f)
        return when (k) {
            Kind.SKIN -> copy(skin = v); Kind.EXPOSURE -> copy(exposure = v); Kind.CONTRAST -> copy(contrast = v)
            Kind.HIGHLIGHTS -> copy(highlights = v); Kind.SHADOWS -> copy(shadows = v); Kind.WARMTH -> copy(warmth = v)
            Kind.TINT -> copy(tint = v); Kind.VIBRANCE -> copy(vibrance = v); Kind.SATURATION -> copy(saturation = v)
            Kind.CLARITY -> copy(clarity = v); Kind.DEHAZE -> copy(dehaze = v); Kind.VIGNETTE -> copy(vignette = v); Kind.GRAIN -> copy(grain = v)
        }
    }

    /** True when brightness or colour readings from the preview no longer describe the real scene. */
    val changesTone get() = copy(clarity = 0f, vignette = 0f, grain = 0f, skin = 0f) != Adjust()

    enum class Kind(val label: String, val twoWay: Boolean = true) {
        SKIN("Smooth skin", false), EXPOSURE("Exposure"), CONTRAST("Contrast"), HIGHLIGHTS("Highlights"), SHADOWS("Shadows"),
        WARMTH("Warmth"), TINT("Tint"), VIBRANCE("Vibrance"), SATURATION("Saturation"), CLARITY("Clarity"), DEHAZE("Dehaze", false),
        VIGNETTE("Vignette", false), GRAIN("Grain", false),
    }
}
