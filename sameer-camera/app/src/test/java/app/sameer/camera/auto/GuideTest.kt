package app.sameer.camera.auto

import org.junit.Assert.*
import org.junit.Test

class GuideTest {
    private fun face(h: Float, cx: Float = .5f) = FaceBox(cx - .1f, .3f, cx + .1f, .3f + h)
    private fun tip(s: Shot, pitch: Float = 0f, roll: Float = 0f, f: FaceBox? = null, m: Motion = Motion(), rec: Boolean = false) = ShotCoach.advise(s, pitch, roll, f, m, rec)

    @Test fun `angles`() {
        assertEquals("Tilt the lens up", tip(Shot.LOW_ANGLE).text); assertTrue(tip(Shot.LOW_ANGLE, 25f).good)
        assertEquals("Tilt the lens down", tip(Shot.BIRDS_EYE).text); assertTrue(tip(Shot.BIRDS_EYE, -85f, 20f).good)
        assertEquals("Straighten the phone", tip(Shot.EYE_LEVEL, roll = 8f).text)
        assertFalse(tip(Shot.DUTCH).good); assertTrue(tip(Shot.DUTCH, roll = -20f).good)
    }

    @Test fun `distance`() {
        assertEquals("Move closer", tip(Shot.CLOSE_UP, f = face(.1f)).text); assertEquals("Step back", tip(Shot.MEDIUM, f = face(.4f)).text)
        assertTrue(tip(Shot.MEDIUM, f = face(.2f)).good)
    }

    @Test fun `movement is judged only while recording`() {
        assertTrue(tip(Shot.PAN).good); assertFalse(tip(Shot.PAN, rec = true).good)
        assertTrue(tip(Shot.PAN, m = Motion(pan = -12f), rec = true).good); assertEquals("Slower", tip(Shot.PAN, m = Motion(pan = 50f), rec = true).text)
        assertFalse(tip(Shot.MEDIUM, m = Motion(tilt = 9f), rec = true).good); assertTrue(tip(Shot.WHIP_PAN, m = Motion(200f), rec = true).good)
        assertEquals("Bring the subject back to the centre", tip(Shot.ORBIT, f = face(.2f, .9f), m = Motion(10f), rec = true).text)
    }

    @Test fun `every shot can be reached and asked for by name`() {
        for (s in Shot.entries) {
            val pitch = s.pitch?.let { (it.start + it.endInclusive) / 2 } ?: 0f
            assertTrue(s.label, tip(s, pitch, if (s.tilted) 20f else 0f, s.face?.let { face((it.start + it.endInclusive) / 2) }).good)
            assertEquals(s.label, listOf(Command.SetShot(s)), Assistant.understand(s.label))
        }
        for (p in ShotPlan.entries) assertTrue(Command.SetPlan(p) in Assistant.understand("plan a ${p.label}"))
    }
}
