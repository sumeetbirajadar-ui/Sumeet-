package app.sameer.camera.auto

import kotlin.math.abs
import kotlin.math.pow
import org.junit.Assert.*
import org.junit.Test

class SteadyLightTest {
    private val iso = 50..6400

    /** A camera looking at an even scene. */
    private fun luma(s: SteadyLight.Setting, light: Double) = (255 * (s.iso * s.shutterNs * light).pow(1 / 2.2)).coerceAtMost(255.0).toFloat()
    private fun lightFor(luma: Float, iso: Int, ns: Long) = (luma / 255.0).pow(2.2) / (iso.toDouble() * ns)

    @Test fun `place decides the mains frequency, not the phone's language`() {
        assertEquals(50, Lamps.hz(listOf("in", "in", "IN", "US"))); assertEquals(50, Lamps.hz(listOf("", null, "IN", "US")))
        assertEquals(60, Lamps.hz(listOf("us", "", null, "IN"))); assertEquals(50, Lamps.hz(listOf(null, "")))
    }

    @Test fun `only whole lamp pulses are safe`() {
        for (d in listOf(100, 50)) assertTrue(Lamps.safe(1_000_000_000L / d, 50))
        assertTrue(Lamps.safe(30_000_000, 50))
        for (d in listOf(30, 60, 120, 125, 240)) assertFalse("1/$d", Lamps.safe(1_000_000_000L / d, 50))
        for (d in listOf(30, 60, 120)) assertTrue("1/$d", Lamps.safe(1_000_000_000L / d, 60))
    }

    @Test fun `steps in only when the phone would flicker, and not in daylight`() {
        val s = SteadyLight()
        repeat(10) { s.consider(5f, 20_000_000, 400, 90f, iso, 30, 50, false) }; assertNull(s.setting)
        repeat(10) { s.consider(12f, 2_000_000, 50, 90f, iso, 30, 50, true) }; assertNull(s.setting)
        repeat(2) { s.consider(5f, 16_666_667, 400, 90f, iso, 30, 50, false) }; assertNull(s.setting)
        s.consider(5f, 16_666_667, 400, 90f, iso, 30, 50, false); assertNotNull(s.setting)
        assertNotNull(SteadyLight().apply { consider(5f, 20_000_000, 400, 90f, iso, 30, 50, true) }.setting)
    }

    @Test fun `taking over keeps the brightness`() {
        val s = SteadyLight(); s.consider(5f, 16_666_667, 600, 90f, iso, 30, 50, true)
        val x = s.setting!!
        assertEquals(1.0, x.iso.toDouble() * x.shutterNs / (600.0 * 16_666_667), .01); assertTrue(Lamps.safe(x.shutterNs, 50))
    }

    @Test fun `follows light changes without ever flickering or hunting`() {
        for (fps in listOf(24, 25, 30, 60)) for (hz in listOf(50, 60)) for (change in listOf(4.0, .25)) {
            val s = SteadyLight(); s.consider(5f, 16_000_000, 500, 100f, iso, fps, hz, true)
            val light = lightFor(100f, 500, 16_000_000) * change
            var moves = 0; var last = s.setting!!; val seen = ArrayList<Float>()
            repeat(120) { i ->
                val y = luma(last, light); seen += y
                val n = s.update(y, null, 0f, null, 0f, .3f, iso, fps, hz)!!
                assertTrue(Lamps.safe(n.shutterNs, hz)); assertTrue(n.shutterNs <= 1_000_000_000L / fps + 1); assertTrue(n.iso in iso)
                val jump = n.iso.toDouble() * n.shutterNs / (last.iso.toDouble() * last.shutterNs)
                assertTrue("jump $jump", jump in .8..1.25)
                if (i > 80 && n != last) moves++
                last = n
            }
            assertEquals("$fps fps, $hz Hz, x$change", 100f, seen.last(), 12f)
            assertTrue("hunting: $moves", moves <= 3)
        }
    }

    @Test fun `gives way in bright light`() {
        val s = SteadyLight(); s.consider(8f, 10_000_000, 60, 100f, iso, 30, 50, true)
        val light = lightFor(100f, 60, 10_000_000) * 8
        var n: SteadyLight.Setting? = s.setting
        repeat(60) { n?.let { x -> n = s.update(luma(x, light), null, 0f, null, 0f, .3f, iso, 30, 50) } }
        assertNull(n); assertNull(s.setting)
    }

    @Test fun `a drawn light does not change the camera's exposure`() {
        val s = SteadyLight(); s.consider(5f, 20_000_000, 400, 100f, iso, 30, 50, true)
        val before = s.setting
        repeat(40) { s.update(35f, 30f, 0f, "low key", 0f, .3f, iso, 30, 50) }
        assertEquals(before, s.setting)
    }

    @Test fun `dark faces are lifted`() {
        val s = SteadyLight(); s.consider(5f, 20_000_000, 400, 100f, iso, 30, 50, true)
        val e = s.setting!!.let { it.iso.toDouble() * it.shutterNs }
        repeat(8) { s.update(100f, 60f, 0f, null, 0f, .3f, iso, 30, 50) }
        assertTrue(s.setting!!.let { it.iso.toDouble() * it.shutterNs } > e * 1.5)
        assertTrue(abs(s.setting!!.shutterNs % 10_000_000) == 0L)
    }
}
