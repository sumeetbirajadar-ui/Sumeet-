package app.sameer.camera.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sameer.camera.R
import app.sameer.camera.auto.*
import app.sameer.camera.camera.*
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

enum class Tab(val label: String) { AUTO("Auto"), MOOD("Mood"), LIGHT("Light"), EFFECTS("Effects"), GUIDE("Guide"), PRO("Pro") }

@Composable
fun PermissionScreen(refused: Boolean, onAllow: () -> Unit) = AppTheme {
    Column(Modifier.fillMaxSize().background(Ink).systemBarsPadding().padding(28.dp), Arrangement.Center) {
        Text("Sameer Camera", fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        Text("To record, the app needs your camera and microphone. Your videos stay on your phone, in the gallery.", color = Soft, lineHeight = 22.sp)
        if (refused) Text("Camera access is off. Allow it to continue.", Modifier.padding(top = 12.dp), Turmeric)
        Spacer(Modifier.height(24.dp))
        Button(onAllow, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(12.dp)) { Text("Allow camera and microphone") }
    }
}

@Composable
fun CameraScreen(
    s: CameraState, a: CameraActions, startTab: Tab = Tab.AUTO, startSettings: Boolean = false, startAsk: Boolean = false,
    onVoice: () -> Unit = {},
    preview: @Composable (Modifier) -> Unit,
) = AppTheme {
    var tab by remember { mutableStateOf(startTab) }
    var settings by remember { mutableStateOf(startSettings) }
    var asking by remember { mutableStateOf(startAsk) }
    var clean by remember { mutableStateOf(false) }
    BackHandler(settings || asking) { settings = false; asking = false }

    val lamp = s.screenLamp?.let { kelvinToRgb(it).color() }
    Box(Modifier.fillMaxSize().background(lamp ?: Ink).systemBarsPadding()) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            StatusBar(s, lamp != null) { settings = true }
            Box(Modifier.fillMaxWidth(if (lamp != null) .62f else 1f).aspectRatio(9f / 16f, matchHeightConstraintsFirst = false)) {
                preview(Modifier.fillMaxSize())
                Viewfinder(s, a, clean) { clean = !clean }
            }
        }
        if (!clean) Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(if (lamp != null) SolidColor(Ink) else Brush.verticalGradient(0f to Color.Transparent, .16f to Color(0xA60B0B0D), .34f to Color(0xE60B0B0D), .6f to Ink))
                .padding(top = 20.dp, bottom = 10.dp),
            Arrangement.spacedBy(10.dp),
        ) {
            Lenses(s, a)
            when (tab) {
                Tab.AUTO -> AutoPanel(s, a) { asking = true }
                Tab.EFFECTS -> EffectsPanel(s, a)
                Tab.GUIDE -> GuidePanel(s, a)
                Tab.MOOD -> MoodPanel(s, a)
                Tab.LIGHT -> LightPanel(s, a)
                Tab.PRO -> ProPanel(s, a)
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.SpaceEvenly) {
                for (t in Tab.entries) Text(
                    t.label, Modifier.selectable(tab == t, role = Role.Tab) { tab = t }.padding(horizontal = 9.dp, vertical = 12.dp),
                    if (tab == t) Turmeric else Color.White, fontWeight = if (tab == t) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
            RecordRow(s, a)
        }
        if (s.countdown > 0) Text("${s.countdown}", Modifier.align(Alignment.Center), fontSize = 120.sp, fontWeight = FontWeight.Light)
        if (s.message != null) Message(s.message, a::dismissMessage)
        if (asking) AskPanel({ asking = false }, { asking = false; onVoice() }) { asking = false; a.ask(it) }
        if (settings) SettingsScreen(s, a) { settings = false }
    }
}

@Composable
private fun StatusBar(s: CameraState, onLamp: Boolean, openSettings: () -> Unit) {
    val ink = if (onLamp) Ink else Color.White
    Row(Modifier.fillMaxWidth().height(52.dp).padding(start = 16.dp, end = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (s.recording) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(if (s.paused) Soft else Kumkum))
            Text("%02d:%02d".format(s.seconds / 60, s.seconds % 60), style = Numbers, fontSize = 17.sp, color = ink)
            AudioMeter(s.audioLevel, Modifier.weight(1f).height(8.dp))
        } else {
            Text(
                listOfNotNull(s.plan.res.label, "${s.plan.fps} fps", if (s.plan.hdr) "HDR" else null, "${s.plan.bitrate(s.prefs.bitrate) / 1_000_000} Mbps").joinToString(" · "),
                Modifier.weight(1f), ink, style = Numbers,
            )
        }
        if (s.live.hot) Text("Hot", color = Kumkum, style = Small, fontWeight = FontWeight.SemiBold)
        Text(if (s.minutesLeft >= 60) "${s.minutesLeft / 60} h ${s.minutesLeft % 60} min" else "${s.minutesLeft} min", color = if (s.minutesLeft < 5 && s.minutesLeft >= 0) Turmeric else ink, style = Numbers)
        Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = openSettings), Alignment.Center) {
            Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_tune), "Settings", Modifier.size(24.dp), ink)
        }
    }
}

@Composable
private fun AudioMeter(level: Float, modifier: Modifier) = Canvas(modifier.semantics { contentDescription = "Sound level" }) {
    // Loudness is felt in decibels, so -50 dB..0 dB fills the bar.
    val db = 20 * ln(level.coerceAtLeast(1e-4f)) / ln(10f)
    val f = ((db + 50) / 50).coerceIn(0f, 1f)
    drawRoundRect(Color(0xFF3A3A40), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height))
    drawRoundRect(if (f > .94f) Kumkum else if (f > .8f) Turmeric else Leaf, size = Size(size.width * f, size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height))
}

@Composable
private fun Viewfinder(s: CameraState, a: CameraActions, clean: Boolean, toggleClean: () -> Unit) {
    var mark by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(mark, s.focusLocked) { if (mark != null && !s.focusLocked) { delay(1800); mark = null } }
    val zoom by rememberUpdatedState(s.zoom)
    Box(
        Modifier.fillMaxSize().clipToBounds()
            .semantics { contentDescription = "Viewfinder. Tap to focus, hold to lock, pinch to zoom, two-finger tap to hide controls." }
            .pointerInput(a) {
                detectTapGestures(
                    onTap = { mark = it; a.focusAt(it.x / size.width, it.y / size.height, false) },
                    onLongPress = { mark = it; a.focusAt(it.x / size.width, it.y / size.height, true) },
                )
            }
            .pointerInput(a) {
                awaitEachGesture {
                    val first = awaitFirstDown(requireUnconsumed = false)
                    var two = false; var scale = 1f; var ended = first.uptimeMillis; val start = zoom
                    do {
                        val e = awaitPointerEvent()
                        if (e.changes.count { it.pressed } >= 2) {
                            two = true
                            scale *= e.calculateZoom()
                            if (abs(scale - 1) > .04f) a.zoom(start * scale)
                            e.changes.forEach { it.consume() }
                        }
                        ended = e.changes[0].uptimeMillis
                    } while (e.changes.any { it.pressed })
                    if (two && abs(scale - 1) <= .04f && ended - first.uptimeMillis < 350) toggleClean()
                }
            },
    ) {
        s.live.overlay?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.FillBounds) }
        Canvas(Modifier.fillMaxSize()) {
            val line = Color.White.copy(alpha = .28f)
            if (s.prefs.grid && !clean) for (i in 1..2) {
                drawLine(line, Offset(size.width * i / 3, 0f), Offset(size.width * i / 3, size.height), 1.dp.toPx())
                drawLine(line, Offset(0f, size.height * i / 3), Offset(size.width, size.height * i / 3), 1.dp.toPx())
            }
            if (!clean && !s.prefs.horizonLock && abs(s.live.roll) > 1f) {
                val turned = when (s.quarter) { 1 -> 90f; 3 -> -90f; else -> 0f }
                rotate(turned) { drawLine(Color.White.copy(.5f), center - Offset(60.dp.toPx(), 0f), center + Offset(60.dp.toPx(), 0f), 1.dp.toPx()) }
                rotate(turned + s.live.roll) { drawLine(Turmeric, center - Offset(44.dp.toPx(), 0f), center + Offset(44.dp.toPx(), 0f), 2.dp.toPx()) }
            }
            mark?.let {
                val r = 34.dp.toPx()
                drawRect(if (s.focusLocked) Turmeric else Color.White, it - Offset(r, r), Size(2 * r, 2 * r), style = Stroke(1.5.dp.toPx()))
            }
            // Tally light: visible from across the room when filming alone.
            if (s.recording && !s.paused) drawRect(Kumkum, style = Stroke(6.dp.toPx()))
        }
        if (!clean) Row(Modifier.fillMaxWidth().padding(10.dp), Arrangement.SpaceBetween, Alignment.Top) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (s.live.shot.isNotEmpty()) Tag(s.live.shot)
                if (s.live.shutterNs > 0) {
                    val film = Film.natural(s.live.shutterNs, s.plan.fps)
                    Tag("1/${(1e9 / s.live.shutterNs).roundToInt()} s · ISO ${s.live.iso}", if (film) Leaf else Color.White)
                }
                if (s.focusLocked) Tag("Focus and exposure locked", Turmeric)
            }
            Scope(s)
        }
        val prompting = s.prefs.prompter && s.prefs.script.isNotBlank()
        s.live.tip?.let { GuideTip(it, if (prompting) 236 else 84) }
        if (prompting) Prompter(s)
    }
}

@Composable
private fun Tag(text: String, color: Color = Color.White) =
    Text(text, Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 4.dp), color, style = Numbers)

@Composable
private fun Scope(s: CameraState) {
    val box = Modifier.size(104.dp, 56.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x99000000))
    s.live.waveform?.let { Image(it.asImageBitmap(), "Waveform", box, contentScale = androidx.compose.ui.layout.ContentScale.FillBounds) }
    s.live.histogram?.let { h ->
        val top = (h.drop(1).dropLast(1).maxOrNull() ?: 1).coerceAtLeast(1)
        Canvas(box.padding(4.dp).semantics { contentDescription = "Histogram" }) {
            val w = size.width / h.size
            h.forEachIndexed { i, n ->
                val y = size.height * (n.toFloat() / top).coerceAtMost(1f)
                drawRect(if (i == h.lastIndex && n > 0) Kumkum else Color.White.copy(.85f), Offset(i * w, size.height - y), Size(w, y))
            }
        }
    }
}

/** Sits at the top, next to the lens, so the speaker's eyes stay on the camera. */
@Composable
private fun BoxScope.Prompter(s: CameraState) {
    val scroll = rememberScrollState()
    LaunchedEffect(s.recording, s.paused, s.prefs.scriptSpeed) {
        if (!s.recording) scroll.scrollTo(0)
        while (s.recording && !s.paused) { scroll.scrollBy(s.prefs.scriptSpeed * 1.3f); delay(16) }
    }
    Text(
        s.prefs.script,
        Modifier.align(Alignment.TopCenter).padding(top = 76.dp, start = 14.dp, end = 14.dp).fillMaxWidth().heightIn(max = 150.dp)
            .clip(RoundedCornerShape(10.dp)).background(Color(0xA6000000)).verticalScroll(scroll, enabled = !s.recording).padding(14.dp),
        fontSize = 23.sp, lineHeight = 32.sp, fontWeight = FontWeight.Medium,
    )
}

@Composable
private fun Lenses(s: CameraState, a: CameraActions) {
    val z = s.limits.zoom
    val stops = listOf(.6f, 1f, 2f, 3f, 5f).filter { it in z }.toMutableList()
    if (z.start < 1f && stops.none { it < 1f }) stops.add(0, z.start)
    val backs = s.lenses.filter { !it.front }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
        val near = stops.minByOrNull { abs(ln(it / s.zoom)) }
        if (stops.size > 1) for (v in stops) {
            val on = v == near
            val shown = if (on) s.zoom else v
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(Color(0x99000000)).clickable(role = Role.Button) { a.zoom(v, true) }
                    .semantics { contentDescription = "Zoom $v times"; selected = on }, Alignment.Center,
            ) { Text((if (shown % 1 < .05f) "${shown.toInt()}" else "%.1f".format(shown)) + "×", color = if (on) Turmeric else Color.White, style = Numbers) }
        }
        if (backs.size > 1 && s.lens?.front != true) for (l in backs) Chip(l.label, l == s.lens) { a.lens(l) }
    }
}

@Composable
private fun Note(text: String, color: Color = Color.White) = Text(text, Modifier.padding(horizontal = 16.dp), color, style = Small, fontSize = 14.sp, lineHeight = 19.sp)

@Composable
private fun AutoPanel(s: CameraState, a: CameraActions, ask: () -> Unit) {
    val coach = s.live.coach
    if (s.prefs.auto) Note(s.autoReason.ifEmpty { "Reading the scene" }) else Note("Auto is off. Your own settings are in use.")
    // Below about 1/45 s, a moving hand or face visibly smears.
    if (s.live.shutterNs > 22_300_000) Note("Low light: fast movement will blur. Add light or hold still.", Turmeric)
    if (coach != null) Note("${coach.pattern}. ${coach.tip}", if (coach.good) Leaf else Turmeric)
    Text(
        "Tell the camera what you want", Modifier.padding(horizontal = 14.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xE62A2A30))
            .border(1.dp, Turmeric.copy(alpha = .6f), RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = ask).padding(16.dp, 13.dp),
    )
    ChipRow {
        Chip("Auto", s.prefs.auto) { a.prefs { it.copy(auto = !it.auto) } }
        for (f in listOf(24, 25, 30, 60)) if (f in s.limits.fps) Chip("$f fps", s.prefs.fps == f) { a.prefs { it.copy(fps = if (it.fps == f) null else f) } }
        for (r in Res.entries) if (r in s.limits.resolutions) Chip(r.label, s.prefs.res == r) { a.prefs { it.copy(res = if (it.res == r) null else r) } }
    }
}

@Composable
private fun MoodPanel(s: CameraState, a: CameraActions) {
    val auto = s.prefs.look == null
    Note(if (auto) (s.mood?.let { "${it.reason}: ${it.look.label}" } ?: "Reading the mood") else s.look.hint)
    val idea = s.mood?.light
    if (auto && idea != null && s.light == null && !s.recording) {
        Text("Add ${idea.label} light", Modifier.clickable(role = Role.Button) { a.light(idea, .7f) }.padding(horizontal = 16.dp, vertical = 10.dp), Turmeric, style = Small, fontWeight = FontWeight.SemiBold)
    }
    ChipRow {
        Chip("Match the place", auto) { a.prefs { it.copy(look = null) } }
        for (l in Look.entries) Chip(l.label, !auto && s.look == l) { a.prefs { it.copy(look = l) } }
    }
}

@Composable
private fun LightPanel(s: CameraState, a: CameraActions) {
    if (s.light != null) Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text("Strength", style = Small)
        Slider(s.lightStrength, { a.light(s.light, it) }, Modifier.weight(1f).semantics { contentDescription = "Light strength" })
        Text("${(s.lightStrength * 100).roundToInt()}%", style = Numbers)
    } else Note("Pick a light. It follows your face.")
    ChipRow {
        Chip("None", s.light == null) { a.light(null) }
        for (l in LightStyle.entries) {
            val k = l.key.toArray().let { val m = it.max().coerceAtLeast(.01f); Color(it[0] / m, it[1] / m, it[2] / m) }
            Chip(l.label, s.light == l, k) { a.light(l, s.lightStrength) }
        }
    }
    ChipRow {
        Chip("Screen light off", s.screenLamp == null) { a.screenLamp(null) }
        for ((n, k) in listOf("Candle" to 2400, "Lamp" to 3000, "Neutral" to 4000, "Daylight" to 5600)) {
            Chip("$n ${k}K", s.screenLamp == k, kelvinToRgb(k).color()) { a.screenLamp(k) }
        }
    }
}

@Composable
private fun EffectsPanel(s: CameraState, a: CameraActions) {
    var kind by remember { mutableStateOf(Adjust.Kind.SKIN) }
    val v = s.adjust[kind]
    ChipRow {
        Chip("No effect", s.effect == null) { a.effect(null) }
        for (e in Effect.entries) Chip(e.label, s.effect == e) { a.effect(e) }
    }
    Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Text("${if (kind.twoWay && v > 0) "+" else ""}${(v * 100).roundToInt()}", Modifier.width(40.dp), if (v != 0f) Turmeric else Color.White, style = Numbers)
        Slider(v, { x -> a.adjust(s.adjust.with(kind, if (abs(x) < .03f) 0f else x)) }, Modifier.weight(1f).semantics { contentDescription = kind.label }, valueRange = (if (kind.twoWay) -1f else 0f)..1f)
        Chip("Reset all", false, enabled = s.adjust != Adjust()) { a.adjust(Adjust()) }
    }
    ChipRow { for (k in Adjust.Kind.entries) Chip(if (s.adjust[k] != 0f) "${k.label} •" else k.label, kind == k) { kind = k } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AskPanel(close: () -> Unit, voice: () -> Unit, send: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable(onClickLabel = "Close", onClick = close).imePadding(), Alignment.BottomCenter) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(Panel).pointerInput(Unit) { detectTapGestures { } }.padding(20.dp),
            Arrangement.spacedBy(14.dp),
        ) {
            Text("What should the camera do?", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(
                text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus), placeholder = { Text("Warm cinematic look, 24 fps", color = Soft) }, maxLines = 3,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions { if (text.isNotBlank()) send(text) },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (t in listOf("Best quality", "Stop flicker", "Video is blurry", "Teaching video", "Food video", "Thoda warm, smooth skin")) Chip(t, false) { send(t) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(voice, Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(12.dp)) { Text("Speak") }
                Button({ send(text) }, Modifier.weight(1f).height(48.dp), enabled = text.isNotBlank(), shape = RoundedCornerShape(12.dp)) { Text("Do it") }
            }
        }
    }
}

private enum class Dial(val label: String) { ISO("ISO"), SHUTTER("Shutter"), FOCUS("Focus"), WB("White balance"), WARMTH("Warmth"), EV("Exposure") }

@Composable
private fun ProPanel(s: CameraState, a: CameraActions) {
    val l = s.limits; val m = s.manual
    val dials = Dial.entries.filter {
        when (it) {
            Dial.ISO -> l.iso != null; Dial.SHUTTER -> l.shutterNs != null; Dial.FOCUS -> l.nearFocus > 0
            Dial.WARMTH -> l.colorControl; Dial.EV -> l.evRange.first < l.evRange.last; Dial.WB -> true
        }
    }
    var dial by remember { mutableStateOf(Dial.WB) }
    if (l.iso == null) Note("This phone doesn't let other apps set ISO or shutter on this lens.", Soft)
    when (dial) {
        Dial.ISO -> if (l.iso != null) LogDial(m.iso?.toFloat(), s.live.iso.toFloat(), l.iso.first.toFloat(), l.iso.last.toFloat(), { "ISO ${it.roundToInt()}" }) { v -> a.manual { it.copy(iso = v?.roundToInt()) } }
        Dial.SHUTTER -> if (l.shutterNs != null) LogDial(
            m.shutterNs?.toFloat(), s.live.shutterNs.toFloat(), maxOf(l.shutterNs.first, 125_000L).toFloat(), 1e9f / s.plan.fps, { "1/${(1e9f / it).roundToInt()} s" },
        ) { v -> a.manual { it.copy(shutterNs = v?.toLong()) } }
        Dial.FOCUS -> Column {
            DialRow(if (m.focus == null) "Auto" else if (m.focus < .05f) "Far" else "${(100 / m.focus).roundToInt()} cm", m.focus ?: s.live.focus, 0f..l.nearFocus.coerceAtLeast(.1f), m.focus != null, { a.manual { it.copy(focus = null) } }) { v -> a.manual { it.copy(focus = v) } }
            ChipRow {
                Chip(if (m.focusA == null) "Set A" else "A set", m.focusA != null) { a.manual { it.copy(focusA = it.focus ?: s.live.focus) } }
                Chip(if (m.focusB == null) "Set B" else "B set", m.focusB != null) { a.manual { it.copy(focusB = it.focus ?: s.live.focus) } }
                Chip("Pull focus A to B", false, enabled = m.focusA != null && m.focusB != null) { a.rackFocus() }
            }
        }
        Dial.WB -> ChipRow { for (w in WhiteBalance.entries) Chip(w.label, m.wb == w) { a.manual { it.copy(wb = w) } } }
        Dial.WARMTH -> DialRow(if (m.warmth == 0f) "Neutral" else if (m.warmth > 0) "Warmer" else "Cooler", m.warmth, -1f..1f, m.warmth != 0f, { a.manual { it.copy(warmth = 0f) } }) { v -> a.manual { it.copy(warmth = if (abs(v) < .04f) 0f else v) } }
        Dial.EV -> DialRow("%+.1f".format(m.ev * l.evStep), m.ev.toFloat(), l.evRange.first.toFloat()..l.evRange.last.toFloat(), m.ev != 0, { a.manual { it.copy(ev = 0) } }) { v -> a.manual { it.copy(ev = v.roundToInt()) } }
    }
    ChipRow {
        for (d in dials) Chip(d.label, dial == d) { dial = d }
        if (l.iso != null) Chip("Film motion", m.shutterNs != null && Film.natural(m.shutterNs, s.plan.fps)) { a.filmShutter() }
        Chip("Zebra", s.prefs.zebra) { a.prefs { it.copy(zebra = !it.zebra) } }
        Chip("Focus peaking", s.prefs.peaking) { a.prefs { it.copy(peaking = !it.peaking) } }
        Chip("False colour", s.prefs.falseColor) { a.prefs { it.copy(falseColor = !it.falseColor) } }
    }
}

/** ISO and shutter double from step to step, so the slider is logarithmic. */
@Composable
private fun LogDial(set: Float?, live: Float, min: Float, max: Float, text: (Float) -> String, change: (Float?) -> Unit) {
    val v = (set ?: live).coerceIn(min, max)
    DialRow(text(v), ln(v / min) / ln(max / min), 0f..1f, set != null, { change(null) }) { change(min * (max / min).pow(it)) }
}

@Composable
private fun DialRow(text: String, value: Float, range: ClosedFloatingPointRange<Float>, manual: Boolean, auto: () -> Unit, change: (Float) -> Unit) = Row(
    Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Text(text, Modifier.width(76.dp), if (manual) Turmeric else Color.White, style = Numbers)
    Slider(value.coerceIn(range), change, Modifier.weight(1f).semantics { contentDescription = "Adjust, now $text" }, valueRange = range)
    Chip("Auto", !manual, onClick = auto)
}

@Composable
private fun RecordRow(s: CameraState, a: CameraActions) = Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    RoundButton(R.drawable.ic_play, "Open last clip", s.quarter, enabled = s.lastClip != null && !s.recording, onClick = a::openLastClip)
    RoundButton(R.drawable.ic_torch, if (s.torch) "Turn torch off" else "Turn torch on", s.quarter, s.torch, s.limits.hasTorch, a::torch)
    val busy = s.recording || s.countdown > 0
    Box(
        Modifier.size(76.dp).clip(CircleShape).border(4.dp, Color.White, CircleShape).clickable(role = Role.Button, onClick = a::record)
            .semantics { contentDescription = if (busy) "Stop recording" else "Start recording" }, Alignment.Center,
    ) { Box(Modifier.size(if (busy) 30.dp else 58.dp).clip(if (busy) RoundedCornerShape(6.dp) else CircleShape).background(Kumkum)) }
    RoundButton(if (s.paused) R.drawable.ic_play else R.drawable.ic_pause, if (s.paused) "Resume recording" else "Pause recording", s.quarter, s.paused, s.recording, a::pause)
    RoundButton(R.drawable.ic_flip, "Switch camera", s.quarter, enabled = !s.recording, onClick = a::flip)
}

@Composable
private fun BoxScope.Message(text: String, dismiss: () -> Unit) {
    LaunchedEffect(text) { delay(4500); dismiss() }
    Text(
        text, Modifier.align(Alignment.TopCenter).padding(top = 112.dp, start = 20.dp, end = 20.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xF22A2A30))
            .clickable(onClickLabel = "Dismiss", onClick = dismiss).semantics { liveRegion = LiveRegionMode.Polite }.padding(16.dp, 12.dp), lineHeight = 21.sp,
    )
}
