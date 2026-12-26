package app.sameer.camera.auto

import org.junit.Assert.*
import org.junit.Test

class MoodTest {
    private fun st(mean: Float = 110f, crushed: Float = 0f) = FrameStats(mean, crushed, 0f, IntArray(64), 0f)
    private fun mood(ev: Float, k: Int, s: FrameStats = st(), color: Float = .1f, face: Boolean = false) =
        MoodReader.read(MoodInput(ev, k, s, color, face)).look

    @Test fun surroundingsPickTheMood() {
        assertEquals(Look.COZY, mood(3f, 2800))
        assertEquals(Look.MOONLIT, mood(3f, 5500))
        assertEquals(Look.NEON, mood(4f, 4000, color = .5f))
        assertEquals(Look.GOLDEN, mood(11f, 3900))
        assertEquals(Look.CLEAN, mood(8f, 5200, st(160f)))
        assertEquals(Look.CINEMATIC, mood(8f, 5200, st(70f, .2f)))
        assertEquals(Look.REFINED, mood(13f, 5500))
    }

    @Test fun moodHoldsSteady() {
        val r = MoodReader(); val day = MoodInput(13f, 5500, st(), .1f, false)
        r.update(day)
        repeat(MoodReader.HOLD - 1) { assertEquals(Look.REFINED, r.update(day.copy(sceneEv = 3f)).look) }
        assertEquals(Look.MOONLIT, r.update(day.copy(sceneEv = 3f)).look)
    }

    @Test fun kelvinSortsWarmFromCool() {
        assertTrue(MoodReader.kelvin(1.2f, 2.5f)!! < 3200)
        assertTrue(MoodReader.kelvin(2.0f, 1.6f)!! > 5000)
        assertNull(MoodReader.kelvin(0f, 1f))
    }

    @Test fun coachNamesTheLight() {
        assertEquals("Flat light", LightCoach.advise(150f, 150f, 90f).pattern)
        assertEquals("Soft side light", LightCoach.advise(160f, 130f, 90f).pattern)
        assertEquals("Dramatic side light", LightCoach.advise(170f, 100f, 60f).pattern)
        assertEquals("Split light", LightCoach.advise(180f, 40f, 60f).pattern)
        assertEquals("Backlit", LightCoach.advise(80f, 80f, 220f).pattern)
        assertEquals("Too dark", LightCoach.advise(40f, 40f, 30f).pattern)
    }

    @Test fun shotNames() {
        assertEquals("Eye level", ShotGuide.angle(0f, 0f)); assertEquals("Low angle", ShotGuide.angle(30f, 0f))
        assertEquals("Bird's eye", ShotGuide.angle(-85f, 0f)); assertEquals("Dutch angle", ShotGuide.angle(0f, 20f))
        assertEquals("Eye level", ShotGuide.angle(0f, 90f)) // phone held sideways is not a Dutch angle
        assertEquals("Close-up", ShotGuide.size(FaceBox(.3f, .2f, .7f, .6f))); assertNull(ShotGuide.size(null))
    }

    @Test fun filmShutter() {
        assertEquals(20_000_000L, Film.shutterNs(25)) // 1/50, which also matches Indian mains lighting
        assertEquals(400, Film.isoFor(200, 40_000_000, 20_000_000))
        assertNull(Film.ndNeeded(100, 100)); assertEquals("ND16", Film.ndNeeded(6, 100))
    }

    @Test fun lampColours() {
        val warm = kelvinToRgb(2400); val cool = kelvinToRgb(9000)
        assertTrue(warm.r > warm.b + .3f); assertTrue(cool.b >= cool.r)
    }

    @Test fun lookCurvesAreValidForCamera2() {
        assertNull(Look.NATURAL.curve(0))
        for (l in Look.entries.filter { it != Look.NATURAL }) for (ch in 0..2) {
            val c = l.curve(ch)!!
            assertEquals(0f, c[0], 0f); assertEquals(1f, c[c.size - 2], 1e-6f)
            for (i in 2 until c.size step 2) { assertTrue(c[i] > c[i - 2]); assertTrue(c[i + 1] >= c[i - 1]) }
            assertTrue(c.all { it in 0f..1f })
        }
    }
}
