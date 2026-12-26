package app.sameer.camera.auto

enum class Gobo { NONE, BLINDS, DAPPLE, BEAM }

/**
 * Live lighting drawn by light.frag. [ambient] multiplies light away from the subject and [key]
 * multiplies light inside a soft pool around the face, offset by [dx], [dy] in face heights.
 * Numbers are multipliers on linear light, so 0.5 is one stop darker.
 */
enum class LightStyle(
    val label: String,
    val ambient: Rgb = Rgb(1f, 1f, 1f),
    val key: Rgb = Rgb(1f, 1f, 1f),
    val radius: Float = 1.6f,
    val dx: Float = 0f,
    val dy: Float = 0f,
    val gobo: Gobo = Gobo.NONE,
    val saturation: Float = 1f,
    val flicker: Float = 0f,
    /** Different colours on the left and right, like two gelled lamps. */
    val left: Rgb = Rgb(1f, 1f, 1f),
    val right: Rgb = Rgb(1f, 1f, 1f),
) {
    HIGH_KEY("High key", Rgb(1.45f, 1.45f, 1.45f), Rgb(1.35f, 1.33f, 1.3f), 2.5f),
    LOW_KEY("Low key", Rgb(.16f, .17f, .19f), Rgb(1.1f, 1.06f, 1f), 1.5f, -.25f, -.1f),
    SPOTLIGHT("Spotlight", Rgb(.06f, .06f, .07f), Rgb(1.35f, 1.3f, 1.2f), 1.7f, 0f, .4f),
    WINDOW("Window", Rgb(.45f, .47f, .52f), Rgb(1.3f, 1.27f, 1.2f), 2f, -.8f, -.2f),
    BLINDS("Venetian blinds", Rgb(.55f, .52f, .48f), Rgb(1.3f, 1.2f, 1.02f), 2.6f, gobo = Gobo.BLINDS),
    DAPPLED("Dappled", Rgb(.6f, .6f, .52f), Rgb(1.35f, 1.27f, 1.05f), 2.6f, gobo = Gobo.DAPPLE),
    FLASHLIGHT("Flashlight beam", Rgb(.12f, .13f, .15f), Rgb(1.25f, 1.27f, 1.3f), 1.6f, gobo = Gobo.BEAM),
    GOLDEN_HOUR("Golden hour", Rgb(.85f, .66f, .45f), Rgb(1.4f, 1.12f, .78f), 2.2f, -.8f, -.3f),
    BLUE_HOUR("Blue hour", Rgb(.5f, .66f, 1f), Rgb(.88f, .96f, 1.15f), 2f),
    MOONLIGHT("Moonlight", Rgb(.16f, .27f, .5f), Rgb(.6f, .78f, 1.1f), 1.9f, .5f, -.5f, saturation = .7f),
    CANDLE("Candlelight", Rgb(.22f, .12f, .06f), Rgb(1.35f, .92f, .5f), 1.6f, .2f, .5f, flicker = .14f),
    FIRELIGHT("Firelight", Rgb(.25f, .1f, .04f), Rgb(1.5f, .8f, .34f), 1.9f, 0f, .9f, flicker = .3f),
    SODIUM("Street lamp", Rgb(.42f, .24f, .07f), Rgb(1.3f, .82f, .3f), 1.9f, 0f, -.8f, saturation = .7f),
    FLUORESCENT("Fluorescent", Rgb(.5f, .72f, .58f), Rgb(.95f, 1.12f, .98f), 2.2f, 0f, -.6f, saturation = .85f),
    RED_ALERT("Emergency red", Rgb(.5f, .04f, .06f), Rgb(1.3f, .32f, .32f), 1.7f, saturation = .6f),
    GELS("Neon gels", Rgb(.5f, .42f, .6f), Rgb(1.1f, 1.02f, 1.12f), 1.5f, left = Rgb(1.5f, .4f, 1.25f), right = Rgb(.35f, 1.05f, 1.5f)),
}
