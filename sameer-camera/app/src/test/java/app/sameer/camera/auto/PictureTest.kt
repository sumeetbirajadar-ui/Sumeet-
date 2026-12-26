package app.sameer.camera.auto

import org.junit.Assert.*
import org.junit.Test

class PictureTest {
    @Test fun `turning to upright and back returns the same place`() {
        for (q in 0..3) {
            val (u, v) = Turn.upright(.2f, .7f, q); val (x, y) = Turn.screen(u, v, q)
            assertEquals(.2f, x, 1e-5f); assertEquals(.7f, y, 1e-5f)
        }
    }

    @Test fun `phone turned anticlockwise puts the right side of the screen on top`() {
        assertEquals(0f, Turn.upright(1f, .5f, 1).second, 1e-5f)
        // 1 2 3      3 6
        // 4 5 6  ->  2 5
        //            1 4
        assertArrayEquals(intArrayOf(3, 6, 2, 5, 1, 4), Turn.pixels(intArrayOf(1, 2, 3, 4, 5, 6), 3, 2, 1))
        assertArrayEquals(intArrayOf(4, 1, 5, 2, 6, 3), Turn.pixels(intArrayOf(1, 2, 3, 4, 5, 6), 3, 2, 3))
        assertArrayEquals(intArrayOf(6, 5, 4, 3, 2, 1), Turn.pixels(intArrayOf(1, 2, 3, 4, 5, 6), 3, 2, 2))
        assertEquals(270, Turn.degrees(1)); assertEquals(90, Turn.degrees(3))
    }

    @Test fun `film shutter avoids lamp flicker in both mains systems`() {
        for (fps in listOf(24, 25, 30)) assertEquals(20_000_000L, Film.shutterNs(fps, 50))
        assertEquals(16_666_666L, Film.shutterNs(30, 60))
        assertEquals(25_000_000L, Film.shutterNs(24, 60)) // 1/40 is nearer to 1/48 than 1/60 is
        assertEquals(10_000_000L, Film.shutterNs(60, 50))
        for (fps in listOf(24, 25, 30, 60)) for (hz in listOf(50, 60)) assertTrue(Film.natural(Film.shutterNs(fps, hz), fps))
        assertFalse(Film.natural(1_000_000, 30))
    }

    @Test fun `film shutter lets go in strong sun and in the dark, without flapping`() {
        assertTrue(Film.hold(false, 400, 50))
        assertFalse(Film.hold(false, 60, 50)); assertTrue(Film.hold(true, 60, 50))
        assertFalse(Film.hold(true, 50, 50)); assertFalse(Film.hold(true, 6400, 50))
        assertFalse(Film.hold(false, 2000, 50)); assertTrue(Film.hold(true, 2000, 50))
    }

    @Test fun `dark scenes stay at 30 fps to limit blur`() {
        val stats = SceneAnalyzer().analyze(IntArray(100) { 40 })
        val d = AutoDirector().update(SceneInput(1f, stats, null, false, false), Capabilities(setOf(Res.UHD), true, false, true, false))
        assertEquals(30, d.plan.fps); assertEquals(Light.NIGHT, d.light)
    }

    @Test fun `aids mark only what they should`() {
        val w = 12; val luma = IntArray(w * w) { if (it % w < 6) 20 else 250 }
        assertNull(Overlay.render(luma, w, w, false, false, false))
        val zebra = Overlay.render(luma, w, w, true, false, false)!!
        assertTrue((0 until w * w).filter { zebra[it] != 0 }.let { m -> m.isNotEmpty() && m.all { luma[it] == 250 } })
        val peak = Overlay.render(luma, w, w, false, true, false)!!
        assertTrue((0 until w * w).filter { peak[it] != 0 }.let { m -> m.isNotEmpty() && m.all { it % w in 5..6 } })
        assertTrue(Overlay.render(luma, w, w, false, false, true)!!.none { it == 0 })
    }

    @Test fun `waveform puts white at the top and black at the bottom`() {
        val wave = Overlay.waveform(intArrayOf(255, 0), 2, 1, 4)
        assertNotEquals(0, wave[0]); assertNotEquals(0, wave[3 * 2 + 1]); assertEquals(2, wave.count { it != 0 })
    }

    @Test fun `refined look is subtle and keeps greys nearly neutral`() {
        var last = -1f
        for (i in 0..100) {
            val v = i / 100f; val g = Look.REFINED.shape(v, 1)
            assertTrue(g >= last); last = g
            assertEquals(v, g, .06f)
            for (c in listOf(0, 2)) assertEquals(g, Look.REFINED.shape(v, c), .02f)
        }
        assertTrue("whites roll off", last < 1f)
    }
}
