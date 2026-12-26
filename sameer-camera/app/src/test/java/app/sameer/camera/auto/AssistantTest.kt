package app.sameer.camera.auto

import app.sameer.camera.auto.Command.*
import org.junit.Assert.*
import org.junit.Test

class AssistantTest {
    private fun ask(s: String) = Assistant.understand(s)
    private fun has(s: String, vararg c: Command) { val got = ask(s); for (x in c) assertTrue("$s -> $got lacks $x", x in got) }

    @Test fun `several requests in one sentence`() {
        val got = ask("Warm cinematic look, 24 fps, start recording in 5 seconds")
        assertEquals(setOf(Change(Adjust.Kind.WARMTH, .4f), SetLook(Look.CINEMATIC), Fps(24), Record(5)), got.toSet())
        assertEquals("recording comes last", Record(5), got.last())
    }

    @Test fun `amount words`() {
        has("a little brighter", Change(Adjust.Kind.EXPOSURE, .2f)); has("very bright", Change(Adjust.Kind.EXPOSURE, .7f)); has("too dark", Change(Adjust.Kind.EXPOSURE, .4f))
    }

    @Test fun `saying no applies only to its own part`() {
        assertEquals(listOf(SetEffect(null), Change(Adjust.Kind.WARMTH, .4f)), ask("remove glitch and warm"))
        has("torch off", Torch(false)); has("no effects", SetEffect(null)); has("no lighting", SetLight(null)); has("less colour", Change(Adjust.Kind.VIBRANCE, -.4f))
        has("don't record", Stop)
    }

    @Test fun `longer phrases win`() {
        assertEquals(listOf(SetLight(LightStyle.GOLDEN_HOUR)), ask("golden hour"))
        assertEquals(listOf(SetEffect(Effect.MONO)), ask("black and white"))
        assertEquals(listOf(Stop), ask("stop recording"))
        assertEquals(listOf(SetEffect(Effect.TEAL_ORANGE)), ask("teal and orange"))
    }

    @Test fun `hindi and kannada`() {
        has("thoda warm", Change(Adjust.Kind.WARMTH, .2f)); has("swalpa belaku", Change(Adjust.Kind.EXPOSURE, .2f)); has("ತುಂಬಾ ಬೆಳಕು", Change(Adjust.Kind.EXPOSURE, .7f))
        has("ರೆಕಾರ್ಡ್ ಶುರು", Record(0)); has("रोशनी", Change(Adjust.Kind.EXPOSURE, .4f)); has("band karo", Stop); has("glitch beda", SetEffect(null))
    }

    @Test fun `camera controls`() {
        has("zoom to 2.5x", Zoom(2.5f)); has("3x", Zoom(3f)); has("zoom out", Zoom(1f)); has("selfie", Flip(true)); has("4k 60fps", Resolution(Res.UHD), Fps(60)); has("wide angle", Zoom(.6f))
    }

    @Test fun `situations set several things`() {
        has("I am making a teaching video", SetLook(Look.REFINED), Fps(25), Steady(true)); has("dance reel", Fps(60), Steady(true))
    }

    @Test fun `best quality keeps the phone's own picture`() = has("best quality", SetLook(Look.NATURAL))

    @Test fun `unknown requests do nothing`() { for (s in listOf("", "hello", "what is the weather", "restart my laptop")) assertEquals(s, emptyList<Command>(), ask(s)) }

    @Test fun `adjustments stay in range and start neutral`() {
        for (k in Adjust.Kind.entries) {
            assertEquals(0f, Adjust()[k], 0f); assertEquals(1f, Adjust().with(k, 5f)[k], 0f); assertEquals(if (k.twoWay) -1f else 0f, Adjust().with(k, -5f)[k], 0f)
        }
        assertFalse(Adjust(skin = .5f).changesTone); assertTrue(Adjust(warmth = .5f).changesTone)
    }
}
