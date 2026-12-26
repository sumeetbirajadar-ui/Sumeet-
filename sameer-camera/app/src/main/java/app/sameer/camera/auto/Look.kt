package app.sameer.camera.auto

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/**
 * Colour moods. Each is a tone curve plus a tint for shadows and highlights. When the phone allows
 * it, its image processor applies the curves before compression, which costs no speed or quality.
 * Otherwise light.frag applies the same formula.
 */
enum class Look(
    val label: String,
    val hint: String,
    val contrast: Float = 0f,
    val shadow: Rgb = Rgb(0f, 0f, 0f),
    val high: Rgb = Rgb(0f, 0f, 0f),
    val lift: Float = 0f,
    val gain: Float = 1f,
    val gamma: Float = 1f,
) {
    REFINED("Refined", "Open midtones, gentle depth, soft whites", .02f, Rgb(-.006f, 0f, .008f), Rgb(.014f, .004f, -.012f), .006f, .975f, .93f),
    NATURAL("Natural", "The phone's own colour and detail. Cleanest."),
    CLEAN("Clean", "Bright and airy", contrast = .015f, gamma = .88f),
    CINEMATIC("Cinematic", "Soft contrast, cool shadows, warm skin", .035f, Rgb(-.03f, 0f, .03f), Rgb(.03f, 0f, -.03f)),
    GOLDEN("Golden", "Warm evening sun", .02f, Rgb(.01f, 0f, -.01f), Rgb(.05f, .015f, -.05f)),
    COZY("Cozy", "Lamp-lit warmth, gentle shadows", .01f, Rgb(.03f, .005f, -.025f), Rgb(.03f, .01f, -.03f)),
    MOONLIT("Moonlit", "Cool, quiet night", .03f, Rgb(-.035f, -.005f, .045f), Rgb(-.02f, 0f, .02f)),
    NEON("Neon", "Magenta and cyan city night", .04f, Rgb(.03f, -.03f, .05f), Rgb(-.015f, .005f, .03f)),
    FLAT("Flat", "Low contrast, for colour grading later", lift = .07f, gain = .83f, gamma = .85f);

    fun shape(v: Float, ch: Int): Float {
        val s = -sin(2 * PI * v).toFloat()        // darkens shadows, lifts highlights
        val sh = (1 - v) * (1 - v) * v * 4        // zero at black, so blacks stay neutral
        val hi = v * v * (1 - v) * 4              // zero at white, so whites stay neutral
        val base = lift + gain * v.pow(gamma)
        return (base + contrast * s + shadow[ch] * sh + high[ch] * hi).coerceIn(0f, 1f)
    }

    /** Alternating input, output points (linear in, display out) for Camera2. Null = the phone's own curve. */
    fun curve(channel: Int, points: Int = 64): FloatArray? {
        if (this == NATURAL) return null
        val out = FloatArray(points * 2)
        var last = 0f
        for (i in 0 until points) {
            val x = (i.toFloat() / (points - 1)).pow(2.2f) // more points in the shadows
            last = maxOf(last, shape(srgb(x), channel))
            out[i * 2] = x; out[i * 2 + 1] = last
        }
        return out
    }

    private fun srgb(x: Float) = if (x <= .0031308f) 12.92f * x else 1.055f * x.pow(1 / 2.4f) - .055f
}

data class Rgb(val r: Float, val g: Float, val b: Float) {
    operator fun get(i: Int) = when (i) { 0 -> r; 1 -> g; else -> b }
    fun toArray() = floatArrayOf(r, g, b)
}
