package app.sameer.camera.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.sameer.camera.auto.*
import app.sameer.camera.camera.*
import java.io.File
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w384dp-h832dp-xhdpi")
class ScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val calls = mutableListOf<String>()
    private val actions = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(CameraActions::class.java)) { me, m, args ->
        when (m.name) { "equals" -> me === args[0]; "hashCode" -> 1; "toString" -> "actions"; else -> { calls += m.name; null } }
    } as CameraActions

    private val phone = CameraState(
        limits = PhoneLimits(50..6400, 100_000L..33_000_000L, 10f, -12..12, 1 / 6f, true, setOf(24, 25, 30, 60), setOf(Res.UHD, Res.FHD, Res.HD), true, true, true, 1, true, .6f..10f),
        live = Live(200, 20_000_000, 4200, 2f, IntArray(64) { (900 - (it - 30) * (it - 30)).coerceAtLeast(0) }, null, FaceBox(.4f, .3f, .6f, .5f), null, 3f, "Medium shot · Eye level", LightCoach.advise(120f, 90f, 80f)),
        lenses = listOf(Lens("0", "Main", false), Lens("1", "Front", true)), lens = Lens("0", "Main", false),
        mood = Mood(Look.GOLDEN, LightStyle.GOLDEN_HOUR, "Low, warm sun"), autoReason = "Exposing for the face.", minutesLeft = 134,
    )

    private fun show(name: String, s: CameraState, tab: Tab = Tab.AUTO, settings: Boolean = false, ask: Boolean = false) {
        // A still can be supplied for screenshots; it is not part of the project.
        val still = System.getenv("SAMEER_STILL")?.let { BitmapFactory.decodeFile(it) }
        rule.setContent {
            CameraScreen(s, actions, tab, settings, ask) { m ->
                if (still != null) Image(still.asImageBitmap(), null, m, contentScale = ContentScale.Crop) else Box(m.background(Color(0xFF6B5B4B)))
            }
        }
        val dir = File("build/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { draw().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun draw(): Bitmap {
        rule.waitForIdle()
        val v = rule.activity.window.decorView
        return Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) }
    }

    @Test fun auto() {
        show("auto", phone)
        rule.onNodeWithContentDescription("Start recording").performClick()
        rule.onNodeWithContentDescription("Switch camera").performClick()
        rule.onNodeWithText("60 fps").performClick()
        assertEquals(listOf("record", "flip", "prefs"), calls)
    }

    @Test fun mood() = show("mood", phone, Tab.MOOD)
    @Test fun light() = show("light", phone.copy(light = LightStyle.GOLDEN_HOUR, lightStrength = .7f), Tab.LIGHT)

    @Test fun pro() {
        show("pro", phone.copy(prefs = Prefs(scope = Scope.WAVEFORM)), Tab.PRO)
        rule.onNodeWithText("ISO").performClick()
        rule.onNodeWithText("ISO 200").assertExists()
    }

    @Test fun guide() {
        show("guide", phone.copy(shot = Shot.BIRDS_EYE, shotPlan = ShotPlan.TEACHING, shotStep = 2, live = phone.live.copy(tip = Tip("Tilt the lens down", false))), Tab.GUIDE)
        rule.onNodeWithText("Dolly in").performScrollTo().performClick()
        assertEquals("shot", calls.last())
    }

    @Test fun effects() {
        show("effects", phone.copy(effect = Effect.GLOW, adjust = Adjust(skin = .4f)), Tab.EFFECTS)
        rule.onNodeWithText("VHS tape").performScrollTo().performClick()
        assertEquals("effect", calls.last())
    }

    @Test fun ask() {
        show("ask", phone, ask = true)
        rule.onNodeWithText("Food video").performClick()
        assertEquals(listOf("ask"), calls)
    }

    @Test fun lockedPhone() = show("locked-phone", phone.copy(limits = PhoneLimits(resolutions = setOf(Res.FHD), fps = setOf(30))), Tab.PRO)

    @Test fun recording() {
        show("recording", phone.copy(recording = true, seconds = 75, audioLevel = .2f, lastClip = Uri.EMPTY, prefs = Prefs(prompter = true, script = "Namaskara! Today we look at how light changes a face, and how one lamp can do the work of three.")))
        rule.onNodeWithContentDescription("Stop recording").assertExists()
        rule.onNodeWithContentDescription("Switch camera").assertIsNotEnabled()
    }

    @Test fun lamp() = show("lamp", phone.copy(screenLamp = 3000, lens = Lens("1", "Front", true)), Tab.LIGHT)
    @Test fun settings() = show("settings", phone, settings = true)
    @Test fun message() = show("message", phone.copy(message = "Saved: 4K · 30 fps · 98 Mbps · H.265"))
    @Test fun permission() { rule.setContent { PermissionScreen(true) { calls += "ask" } }; rule.onNodeWithText("Allow camera and microphone").performClick(); assertEquals(listOf("ask"), calls) }
}
