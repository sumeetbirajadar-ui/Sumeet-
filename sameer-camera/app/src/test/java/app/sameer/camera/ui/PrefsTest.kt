package app.sameer.camera.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.sameer.camera.auto.Look
import app.sameer.camera.camera.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PrefsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store = PrefsStore(context)
    private val old = context.getSharedPreferences("camera", Context.MODE_PRIVATE)

    @Test fun `a new or updated install uses the phone's own picture`() {
        assertEquals(Look.NATURAL, store.load().look)
        old.edit().putBoolean("auto", true).putString("look", null).commit()
        assertEquals(Look.NATURAL, store.load().look)
        assertEquals(Look.NATURAL, CameraState().look)
    }

    @Test fun `a look picked in an earlier version is kept`() {
        old.edit().putString("look", "GOLDEN").commit()
        assertEquals(Look.GOLDEN, store.load().look)
    }

    @Test fun `every choice survives a restart`() {
        for (l in Look.entries + null) {
            val p = Prefs(look = l, crisp = false, lampFix = LampFix.HZ50); store.save(p); assertEquals(p, store.load())
        }
    }
}
