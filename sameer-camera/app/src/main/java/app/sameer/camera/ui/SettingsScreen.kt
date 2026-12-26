package app.sameer.camera.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sameer.camera.R
import app.sameer.camera.auto.BitrateTier
import app.sameer.camera.camera.*

@Composable
fun SettingsScreen(s: CameraState, a: CameraActions, close: () -> Unit) = Surface(Modifier.fillMaxSize(), color = Ink, contentColor = androidx.compose.ui.graphics.Color.White) {
    val p = s.prefs; val l = s.limits
    Column {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("Settings", fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            RoundButton(R.drawable.ic_close, "Close settings", onClick = close)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding()) {
            Heading("Picture")
            Pick("Detail kept", BitrateTier.entries, p.bitrate, { "${it.label} ${s.plan.bitrate(it) / 1_000_000} Mbps" }) { v -> a.prefs { it.copy(bitrate = v) } }
            Pick("File type", Codec.entries, p.codec, { it.label }) { v -> a.prefs { it.copy(codec = v) } }
            Text("H.265 keeps more detail. H.264 opens on older computers.", color = Soft, style = Small)
            Pick("Stop flicker from lamps", LampFix.entries, p.lampFix, { it.label }) { v -> a.prefs { it.copy(lampFix = v) } }
            Text("If tube lights still flicker, choose Strong.", color = Soft, style = Small)
            Switch("Crisp detail", "Sharper edges. Turn off for a softer film look or if you sharpen later.", p.crisp) { v -> a.prefs { it.copy(crisp = v) } }
            Switch("Steady video", if (l.stabilization) "Smooths hand shake. Crops the edges slightly." else "Not offered by this lens.", p.stabilize && l.stabilization, l.stabilization) { v -> a.prefs { it.copy(stabilize = v) } }
            Switch("Horizon lock", "Keeps the picture level when your hand tilts, up to 10°. Uses a tighter crop.", p.horizonLock) { v -> a.prefs { it.copy(horizonLock = v) } }
            Switch("HDR", if (l.hdr) "More range for bright scenes. Instagram and some editors change its colours." else "Not offered by this lens.", p.hdr && l.hdr, l.hdr) { v -> a.prefs { it.copy(hdr = v) } }
            Switch("Film motion", if (l.shutterPriority) "Softer, cinema-like movement. Leave it off for the sharpest movement." else "Your phone can't hold this in Auto. Use Film motion in the Pro tab.", p.filmMotion && l.shutterPriority, l.shutterPriority) { v -> a.prefs { it.copy(filmMotion = v) } }
            Switch("Hold colours while recording", "Stops white balance from drifting during a clip.", p.lockWbOnRecord) { v -> a.prefs { it.copy(lockWbOnRecord = v) } }

            Heading("On screen")
            Pick("Exposure graph", Scope.entries, p.scope, { it.label }) { v -> a.prefs { it.copy(scope = v) } }
            Switch("Grid", null, p.grid) { v -> a.prefs { it.copy(grid = v) } }
            Switch("Light coach", "Tells you where to move for better light on your face.", p.coach) { v -> a.prefs { it.copy(coach = v) } }

            Heading("Recording")
            Pick("Countdown", listOf(0, 3, 5, 10), p.countdown, { if (it == 0) "Off" else "$it s" }) { v -> a.prefs { it.copy(countdown = v) } }
            Switch("Volume buttons start and stop", null, p.volumeKey) { v -> a.prefs { it.copy(volumeKey = v) } }

            Heading("Teleprompter")
            Switch("Show script near the lens", "It scrolls while you record and is never in the video.", p.prompter) { v -> a.prefs { it.copy(prompter = v) } }
            if (p.prompter) {
                OutlinedTextField(p.script, { v -> a.prefs { it.copy(script = v) } }, Modifier.fillMaxWidth(), label = { Text("Script") }, minLines = 4)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Speed", Modifier.width(64.dp))
                    Slider(p.scriptSpeed, { v -> a.prefs { it.copy(scriptSpeed = v) } }, valueRange = .3f..3f)
                }
            }

            Heading("Your phone")
            Text("Phone makers can hide lenses and modes from other apps. This lists what yours allows.", color = Soft, style = Small)
            OutlinedButton(a::shareReport, Modifier.padding(top = 8.dp, bottom = 32.dp), shape = RoundedCornerShape(10.dp)) { Text("Share phone report") }
        }
    }
}

@Composable
private fun Heading(text: String) = Text(text, Modifier.padding(top = 24.dp, bottom = 6.dp), Turmeric, fontWeight = FontWeight.SemiBold)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Pick(label: String, options: List<T>, now: T, name: (T) -> String, change: (T) -> Unit) = Column(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
    Text(label)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { for (o in options) Chip(name(o), o == now) { change(o) } }
}
