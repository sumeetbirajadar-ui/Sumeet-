package app.sameer.camera.auto

import org.junit.Assert.*
import org.junit.Test

class AutoTest {
    private val all = Capabilities(setOf(Res.UHD, Res.FHD, Res.HD), true, true, true, true)
    private fun stats(motion: Float = 0f, clipped: Float = 0f, crushed: Float = 0f) =
        FrameStats(110f, crushed, clipped, IntArray(64), motion)
    private fun scene(ev: Float?, s: FrameStats = stats(), hot: Boolean = false, hdr: Boolean = false, face: Float? = null) =
        SceneInput(ev, s, face, hot, hdr)
    private fun settle(i: SceneInput, c: Capabilities = all, d: AutoDirector = AutoDirector()): Decision {
        var r = d.update(i, c); repeat(30) { r = d.update(i, c) }; return r
    }

    @Test fun sceneBrightnessMatchesPhotographyRules() {
        // Sunny 16: f/16, 1/100 s, ISO 100 is about EV 15.
        assertEquals(14.6f, SceneAnalyzer.sceneEv(16f, 10_000_000, 100), .1f)
        // f/1.8, 1/25 s, ISO 3200 is a dark room.
        assertTrue(SceneAnalyzer.sceneEv(1.8f, 40_000_000, 3200) < 3.5f)
    }

    @Test fun sixtyFpsOnlyInDaylightWithMotion() {
        assertEquals(60, settle(scene(12f, stats(motion = .1f))).plan.fps)
        assertEquals(30, settle(scene(12f)).plan.fps)
        assertEquals(30, settle(scene(6f, stats(motion = .1f))).plan.fps)
        assertEquals(30, settle(scene(12f, stats(motion = .1f)), all.copy(fps60 = false)).plan.fps)
    }

    @Test fun nightUsesBoostOnlyIfPhoneHasIt() {
        assertTrue(settle(scene(1f)).lowLightBoost)
        assertFalse(settle(scene(1f), all.copy(lowLightBoost = false)).lowLightBoost)
        assertFalse(settle(scene(6f)).lowLightBoost)
    }

    @Test fun hdrNeedsPermissionContrastAndSupport() {
        val hard = stats(clipped = .1f, crushed = .1f)
        assertTrue(settle(scene(12f, hard, hdr = true)).plan.hdr)
        assertFalse(settle(scene(12f, hard, hdr = false)).plan.hdr)
        assertFalse(settle(scene(12f, hdr = true)).plan.hdr)
        assertFalse(settle(scene(12f, hard, hdr = true), all.copy(hdr = false)).plan.hdr)
    }

    @Test fun heatDropsResolution() = assertEquals(Res.FHD, settle(scene(12f, hot = true)).plan.res)

    @Test fun briefChangeDoesNotRestartCamera() {
        val d = AutoDirector()
        val before = settle(scene(12f), d = d).plan
        repeat(AutoDirector.HOLD - 1) { assertEquals(before, d.update(scene(12f, hot = true), all).plan) }
        assertNotEquals(before, d.update(scene(12f, hot = true), all).plan)
    }

    @Test fun lightLevelDoesNotFlickerAtBoundary() {
        assertEquals(Light.DAYLIGHT, AutoDirector.classify(8.6f, Light.DAYLIGHT))
        assertEquals(Light.INDOOR, AutoDirector.classify(8.6f, Light.INDOOR))
    }

    @Test fun fallbacksStartWithWishAndGiveUpResolutionLast() {
        val f = RecordingPlan(Res.UHD, 60, true, true).fallbacks()
        assertEquals(RecordingPlan(Res.UHD, 60, true, true), f.first())
        assertEquals(RecordingPlan(Res.HD, 30, false, false), f.last())
        assertTrue(f.indexOf(RecordingPlan(Res.UHD, 30, false, false)) < f.indexOfFirst { it.res == Res.FHD })
        assertTrue(RecordingPlan(Res.FHD, 24, false, false).fallbacks().all { it.fps == 24 })
    }

    /** Closed loop: a dark face must brighten and then stay put, not oscillate. */
    @Test fun exposureAssistSettles() {
        for (start in listOf(50f, 75f, 120f, 210f)) {
            var i = 0; val seen = mutableListOf<Int>()
            repeat(40) {
                val face = start * Math.pow(2.0, i / 6.0 / 2.2 * 2).toFloat()
                i = ExposureAssist.next(i, -12..12, 1 / 6f, stats(), face); seen += i
            }
            assertEquals("start $start", 1, seen.takeLast(20).distinct().size)
            assertTrue(i in -6..6)
        }
    }

    @Test fun exposureAssistProtectsHighlightsAndRespectsPhoneRange() {
        assertEquals(-1, ExposureAssist.next(0, -12..12, 1 / 6f, stats(clipped = .2f), null))
        assertEquals(0, ExposureAssist.next(0, 0..0, 0f, stats(clipped = .2f), null))
    }

    @Test fun exposureChangeIsNotMotion() {
        val a = SceneAnalyzer(); val f = IntArray(1000) { it % 200 }
        a.analyze(f)
        assertEquals(0f, a.analyze(IntArray(1000) { f[it] + 20 }).motion, .001f)
        assertTrue(a.analyze(IntArray(1000) { 199 - it % 200 }).motion > .05f)
    }

    @Test fun faceLumaReadsTheFaceOnly() {
        val w = 10; val l = IntArray(100) { if (it % w >= 5) 200 else 10 }
        assertEquals(200f, SceneAnalyzer().faceLuma(l, w, 10, FaceBox(.5f, 0f, 1f, 1f))!!, .1f)
        assertNull(SceneAnalyzer().faceLuma(l, w, 10, FaceBox(1f, 1f, 1f, 1f)))
    }

    @Test fun bitrateIsHigherThanTypicalPhoneDefault() =
        assertEquals(100_000_000, RecordingPlan(Res.UHD, 30, false).bitrate(BitrateTier.HIGH))
}
