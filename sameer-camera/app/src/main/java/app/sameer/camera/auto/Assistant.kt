package app.sameer.camera.auto

import app.sameer.camera.camera.Codec
import app.sameer.camera.camera.WhiteBalance

/** What the user asked for, in terms the camera can act on. */
sealed interface Command {
    data class SetLook(val look: Look?) : Command
    data class SetLight(val style: LightStyle?) : Command
    data class SetShot(val shot: Shot?) : Command
    data class SetPlan(val plan: ShotPlan) : Command
    data class SetEffect(val effect: Effect?) : Command
    data class Change(val kind: Adjust.Kind, val by: Float) : Command
    data class Fps(val fps: Int) : Command
    data class Resolution(val res: Res) : Command
    data class Zoom(val ratio: Float) : Command
    data class Flip(val front: Boolean?) : Command
    data class Torch(val on: Boolean) : Command
    data class Steady(val on: Boolean) : Command
    data class Level(val on: Boolean) : Command
    data class Hdr(val on: Boolean) : Command
    data class Set(val option: Option, val on: Boolean) : Command
    data class Bitrate(val tier: BitrateTier) : Command
    data class File(val codec: Codec) : Command
    data class White(val wb: WhiteBalance) : Command
    /** Null hands it back to the camera. */
    data class Iso(val iso: Int?) : Command
    data class Shutter(val ns: Long?) : Command
    data class Pause(val on: Boolean) : Command
    data object NoFlicker : Command
    /** The cleanest picture the phone can give: highest quality, nothing added. */
    data object Clean : Command
    data class Record(val delaySeconds: Int) : Command
    data object Stop : Command
    data object Auto : Command
    data object Reset : Command
}

/** On and off settings that can be asked for by name. */
enum class Option(val label: String) {
    CRISP("crisp detail"), GRID("grid"), ZEBRA("zebra"), PEAKING("focus peaking"), PROMPTER("teleprompter"),
    COACH("light coach"), FILM("film motion"), HOLD_COLOUR("colour hold")
}

/**
 * Turns a typed or spoken request into camera commands, entirely on the phone. It knows a fixed set
 * of words in English plus common Hindi and Kannada ones, so it answers instantly and works offline.
 */
object Assistant {
    private class Rule(val words: List<String>, val make: (on: Boolean, amount: Float) -> List<Command>)

    private fun rule(words: String, make: (Boolean, Float) -> List<Command>) = Rule(words.split('|'), make)
    private fun look(l: Look, words: String) = rule(words) { on, _ -> listOf(Command.SetLook(if (on) l else Look.NATURAL)) }
    private fun light(l: LightStyle, words: String) = rule(words) { on, _ -> listOf(Command.SetLight(if (on) l else null)) }
    private fun effect(e: Effect, words: String) = rule(words) { on, _ -> listOf(Command.SetEffect(if (on) e else null)) }
    private fun change(k: Adjust.Kind, sign: Int, words: String) = rule(words) { on, a -> listOf(Command.Change(k, if (on) sign * a else -sign * a)) }
    private fun scene(words: String, vararg c: Command) = rule(words) { on, _ -> if (on) c.toList() else emptyList() }

    private fun option(o: Option, words: String) = rule(words) { on, _ -> listOf(Command.Set(o, on)) }
    /** A complaint names what is wrong, so "no" or "not" beside it doesn't reverse the cure. */
    private fun cure(words: String, vararg c: Command) = rule(words) { _, _ -> c.toList() }

    // Longer phrases are matched first, so "golden hour" wins over "golden".
    private val rules: List<Pair<String, Rule>> = listOf(
        // Whole situations
        scene("interview|podcast|talking to camera|talking head|teaching|lecture|class video|lesson|ಪಾಠ|पढ़ाना", Command.SetLook(Look.REFINED), Command.Fps(25), Command.Change(Adjust.Kind.SKIN, .3f), Command.Steady(true)),
        scene("product|unboxing|jewellery|jewelry", Command.SetLook(Look.CLEAN), Command.Change(Adjust.Kind.CLARITY, .3f), Command.Resolution(Res.UHD)),
        scene("food|cooking|recipe|khana|khaana|oota|खाना|ಊಟ|ಅಡುಗೆ", Command.SetLook(Look.CLEAN), Command.Change(Adjust.Kind.WARMTH, .2f), Command.Change(Adjust.Kind.VIBRANCE, .3f)),
        scene("sports|dance|running|kids playing|action|cricket|नाच|ನೃತ್ಯ", Command.Fps(60), Command.Steady(true)),
        scene("vlog|travel|walking|यात्रा|ಪ್ರವಾಸ", Command.SetLook(Look.REFINED), Command.Steady(true)),
        scene("romantic|wedding|shaadi|shadi|maduve|शादी|ಮದುವೆ", Command.SetLook(Look.GOLDEN), Command.SetEffect(Effect.GLOW)),
        scene("horror|scary|darr|bhaya|डरावना|ಭಯ", Command.SetLook(Look.MOONLIT), Command.SetLight(LightStyle.FLASHLIGHT)),
        scene("for editing|colour grade|color grade|edit later", Command.SetLook(Look.FLAT)),
        // Looks
        look(Look.REFINED, "refined|professional|premium|sundar|chennagi|सुंदर|ಚೆನ್ನಾಗಿ"),
        look(Look.CLEAN, "clean|neat|airy|saaf|saf|साफ|ಸ್ವಚ್ಛ"), look(Look.CINEMATIC, "cinematic|movie look|film look|filmy|cinema|फिल्मी|ಸಿನಿಮಾ"),
        look(Look.GOLDEN, "golden|evening look"), look(Look.COZY, "cozy|cosy"), look(Look.MOONLIT, "moonlit|night look"),
        look(Look.NEON, "neon look|neon"), look(Look.FLAT, "flat"), look(Look.NATURAL, "natural|original colours|original colors"),
        rule("match the place|match the mood|match surroundings|auto mood") { _, _ -> listOf(Command.SetLook(null)) },
        // Lights
        light(LightStyle.LOW_KEY, "low key|dramatic light|dramatic"), light(LightStyle.HIGH_KEY, "high key"),
        light(LightStyle.SPOTLIGHT, "spotlight|spot light"), light(LightStyle.WINDOW, "window light"), light(LightStyle.BLINDS, "venetian blinds|blinds"),
        light(LightStyle.DAPPLED, "dappled|tree shadow|leaf shadow|leaves"), light(LightStyle.FLASHLIGHT, "flashlight beam|torch beam"),
        light(LightStyle.GOLDEN_HOUR, "golden hour|sunset light|sunset"), light(LightStyle.MOONLIGHT, "moonlight|moon light"),
        light(LightStyle.CANDLE, "candlelight|candle light|candle|diya"), light(LightStyle.GELS, "neon light|neon lights|neon gels|club light"),
        rule("lights off|lighting off|remove light|remove lighting|no lighting") { _, _ -> listOf(Command.SetLight(null)) },
        // Effects
        effect(Effect.MONO, "black and white|black & white|monochrome|b&w|b and w"), effect(Effect.FADED, "faded film|faded|vintage"),
        effect(Effect.GLOW, "dream glow|dreamy|glow"), effect(Effect.LEAK, "light leak"), effect(Effect.TEAL_ORANGE, "teal and orange|teal orange"),
        effect(Effect.OLD_FILM, "old film|old movie|silent film"), effect(Effect.VHS, "vhs|video tape|90s|retro"), effect(Effect.GLITCH, "glitch"),
        effect(Effect.PRISM, "prism|rainbow"), effect(Effect.MIRROR, "mirror"), effect(Effect.KALEIDO, "kaleidoscope"),
        effect(Effect.TILT_BLUR, "tilt blur|tilt shift|miniature"), effect(Effect.MOSAIC, "mosaic|pixelate"), effect(Effect.BARS, "cinema bars|black bars|letterbox"),
        rule("remove effect|remove effects|no effect|no effects|effects off|effect off|no filter|remove filter") { _, _ -> listOf(Command.SetEffect(null)) },
        // Adjustments
        change(Adjust.Kind.EXPOSURE, 1, "brighter|bright|brightness|too dark|more light|roshni|belaku|ujala|रोशनी|उजाला|ಬೆಳಕು"),
        change(Adjust.Kind.EXPOSURE, -1, "darker|too bright|kam roshni|kattale|अंधेरा|ಕತ್ತಲೆ"),
        change(Adjust.Kind.WARMTH, 1, "warmer|warm|garam|गरम|ಬೆಚ್ಚಗೆ"), change(Adjust.Kind.WARMTH, -1, "cooler|cool|cold|thanda|ठंडा|ತಂಪು"),
        change(Adjust.Kind.CONTRAST, 1, "contrast|punchy"), change(Adjust.Kind.VIBRANCE, 1, "vibrant|colourful|colorful|more colour|more color|rangeen|रंगीन|ಬಣ್ಣ"),
        change(Adjust.Kind.VIBRANCE, -1, "muted|less colour|less color"), change(Adjust.Kind.CLARITY, 1, "clarity|clearer"),
        change(Adjust.Kind.CLARITY, -1, "softer|soft"), change(Adjust.Kind.DEHAZE, 1, "dehaze|haze|foggy|fog"),
        change(Adjust.Kind.SKIN, 1, "smooth skin|skin smoothing|smooth face|beauty|glowing skin"), change(Adjust.Kind.VIGNETTE, 1, "vignette|dark edges"),
        change(Adjust.Kind.GRAIN, 1, "film grain|grain"), change(Adjust.Kind.SHADOWS, 1, "lift shadows|open shadows|shadows"), change(Adjust.Kind.HIGHLIGHTS, -1, "recover highlights|highlights"),
        // Problems, said the way people say them
        cure("best quality|good quality|bad quality|poor quality|low quality|video quality|picture quality|quality|clear video|clear picture|clear|not clear|neat and clean|grainy|noisy|noise|saaf video|quality kharab|quality chennagilla|ಗುಣಮಟ್ಟ|ಸ್ಪಷ್ಟ|क्वालिटी", Command.Clean),
        cure("blurry|blurred|blur|blurr|out of focus|dhundla|धुंधला|ಮಸುಕು", Command.Set(Option.CRISP, true), Command.Set(Option.FILM, false), Command.Steady(true)),
        cure("flicker|flickers|flickering|flickr|tube light|tubelight|led light|ac light|light blinking|blinking|ಮಿನುಗು|झिलमिल", Command.NoFlicker),
        cure("shaking|shakes|shake|hilta|alugadutte|हिलता|ಅಲುಗಾಡು", Command.Steady(true)),
        cure("yellowish|too yellow|too warm|too orange", Command.Change(Adjust.Kind.WARMTH, -.3f)), cure("bluish|too blue|too cold|too cool", Command.Change(Adjust.Kind.WARMTH, .3f)),
        cure("dull|faded colours|faded colors", Command.Change(Adjust.Kind.VIBRANCE, .35f), Command.Change(Adjust.Kind.CONTRAST, .2f)),
        cure("dark", Command.Change(Adjust.Kind.EXPOSURE, .4f)),
        cure("instagram|whatsapp|old computer", Command.File(Codec.AVC), Command.Hdr(false)), cure("small file|less storage|save space|save storage", Command.Bitrate(BitrateTier.STANDARD)),
        cure("night|raat|ratri|रात|ರಾತ್ರಿ", Command.Fps(30), Command.NoFlicker, Command.SetLook(Look.NATURAL)),
        // Settings by name
        option(Option.CRISP, "crisp detail|crisp|sharpness|sharpening|sharper|sharp"), option(Option.GRID, "grid lines|gridlines|grid"), option(Option.ZEBRA, "zebra"),
        option(Option.PEAKING, "focus peaking|peaking"), option(Option.PROMPTER, "teleprompter|prompter|script"), option(Option.COACH, "light coach|coach"),
        option(Option.FILM, "film motion|motion blur"), option(Option.HOLD_COLOUR, "hold colours|hold colors"),
        cure("maximum detail|max detail|maximum quality|max quality|highest quality|max bitrate|highest bitrate", Command.Clean, Command.Bitrate(BitrateTier.MAX)),
        cure("h.264|h264", Command.File(Codec.AVC)), cure("h.265|h265|hevc", Command.File(Codec.HEVC)),
        rule("lock white balance|white balance lock|lock colours|lock colors") { on, _ -> listOf(Command.White(if (on) WhiteBalance.LOCK else WhiteBalance.AUTO)) },
        cure("auto white balance|white balance auto", Command.White(WhiteBalance.AUTO)), cure("white balance bulb|white balance indoor", Command.White(WhiteBalance.INCANDESCENT)),
        cure("white balance tube", Command.White(WhiteBalance.FLUORESCENT)), cure("white balance daylight|white balance sun", Command.White(WhiteBalance.DAYLIGHT)), cure("white balance cloudy|white balance cloud", Command.White(WhiteBalance.CLOUDY)),
        cure("auto iso|iso auto|auto shutter|shutter auto|auto exposure", Command.Iso(null), Command.Shutter(null)),
        cure("pause recording|pause", Command.Pause(true)), cure("resume recording|resume|continue", Command.Pause(false)),
        // Camera
        rule("4k|uhd") { _, _ -> listOf(Command.Resolution(Res.UHD)) }, rule("1080p|1080|full hd") { _, _ -> listOf(Command.Resolution(Res.FHD)) },
        rule("steady|stable|stabilize|stabilise|no shake|shaky") { on, _ -> listOf(Command.Steady(on)) },
        rule("horizon lock|horizon|keep it level|level") { on, _ -> listOf(Command.Level(on)) }, rule("hdr") { on, _ -> listOf(Command.Hdr(on)) },
        rule("torch|flash|flashlight|टॉर्च|ಟಾರ್ಚ್") { on, _ -> listOf(Command.Torch(on)) },
        rule("selfie|front camera|front") { _, _ -> listOf(Command.Flip(true)) }, rule("back camera|rear camera") { _, _ -> listOf(Command.Flip(false)) },
        rule("switch camera|flip camera|flip") { _, _ -> listOf(Command.Flip(null)) },
        rule("ultra wide|ultrawide|wide angle|wider|wide") { _, _ -> listOf(Command.Zoom(.6f)) },
        rule("stop recording|stop video|stop|band karo|bas karo|nillisu|बंद करो|ನಿಲ್ಲಿಸು") { _, _ -> listOf(Command.Stop) },
        rule("start recording|start video|record|start|shuru karo|shuru|shuru maadi|शुरू|रिकॉर्ड|ಶುರು|ರೆಕಾರ್ಡ್") { on, _ -> if (on) listOf(Command.Record(0)) else listOf(Command.Stop) },
        rule("automatic|auto mode|full auto|auto") { _, _ -> listOf(Command.Auto) },
        rule("reset|clear all|remove everything|start over|undo everything") { _, _ -> listOf(Command.Reset) },
        rule("guide off|shooting guide off|stop guide|no guide") { _, _ -> listOf(Command.SetShot(null)) },
        rule("over shoulder") { _, _ -> listOf(Command.SetShot(Shot.OVER_SHOULDER)) }, rule("top view|top angle|top shot|from above") { _, _ -> listOf(Command.SetShot(Shot.BIRDS_EYE)) },
    ).plus(Shot.entries.map { s -> rule(s.label.lowercase()) { on, _ -> listOf(Command.SetShot(if (on) s else null)) } })
        .plus(ShotPlan.entries.map { p -> rule("${p.label.lowercase()} plan|plan a ${p.label.lowercase()}|guide ${p.label.lowercase()}") { _, _ -> listOf(Command.SetPlan(p)) } })
        .flatMap { r -> r.words.map { it to r } }.sortedByDescending { it.first.length }

    private val off = setOf("no", "not", "without", "remove", "off", "disable", "dont", "don't", "less", "reduce", "mat", "nahi", "beda", "kam", "kadime", "मत", "नहीं", "कम", "ಬೇಡ", "ಕಡಿಮೆ")
    private val little = setOf("little", "slightly", "bit", "subtle", "thoda", "swalpa", "थोड़ा", "ಸ್ವಲ್ಪ")
    private val lots = setOf("very", "lot", "much", "strong", "really", "bahut", "tumba", "बहुत", "ತುಂಬಾ")

    private val vocabulary by lazy { rules.flatMap { it.first.split(' ') }.toSet() }
    private val known by lazy { vocabulary.filter { w -> w.length >= 7 && w.all { it in 'a'..'z' } } }

    /** Forgives one wrong, missing, extra or swapped letter in a long word. */
    private fun spell(word: String): String {
        if (word.length < 6 || word in vocabulary || word.any { it !in 'a'..'z' }) return word
        return known.singleOrNull { it[0] == word[0] && near(it, word) } ?: word
    }

    private fun near(a: String, b: String): Boolean {
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        val i = a.commonPrefixWith(b).length
        val x = a.drop(i); val y = b.drop(i)
        return x.drop(1) == y.drop(1) || x.drop(1) == y || x == y.drop(1) ||
            (x.length > 1 && y.length > 1 && x[0] == y[1] && x[1] == y[0] && x.drop(2) == y.drop(2))
    }

    fun understand(request: String): List<Command> {
        // Each clause carries its own "no" and "a little".
        val clauses = request.lowercase().replace("black and white", "b&w").replace("teal and orange", "teal orange")
            .split(Regex("\\.(?!\\d)|[,;!?।\\n]+|\\b(?:and|then|but|with|aur|mattu|lekin|aamele)\\b|(?<= )(?:और|ಮತ್ತು)(?= )"))
        val out = LinkedHashMap<Any, Command>()
        // A later request about the same thing replaces the earlier one.
        fun add(c: Command) { val key = when (c) { is Command.Change -> c.kind; is Command.Set -> c.option; else -> c::class }; out.remove(key); out[key] = c }

        for (raw in clauses) {
            var text = " " + raw.trim().replace(Regex("\\s+"), " ") + " "
            fun take(r: Regex): MatchResult? = r.find(text)?.also { text = text.replaceRange(it.range, " ") }
            take(Regex(" iso (?:to |at )?(\\d{2,5})(?= )"))?.let { add(Command.Iso(it.groupValues[1].toInt())) }
            (take(Regex(" (?:shutter(?: speed)?(?: to| at)? )?1/(\\d{2,4})(?= )")) ?: take(Regex(" shutter(?: speed)?(?: to| at)? (\\d{2,4})(?= )")))
                ?.let { m -> m.groupValues[1].toLong().takeIf { it >= 24 }?.let { add(Command.Shutter(1_000_000_000L / it)) } }
            take(Regex("(\\d{2}) ?(?:fps|frames)"))?.let { m -> m.groupValues[1].toInt().takeIf { it in setOf(24, 25, 30, 60) }?.let { add(Command.Fps(it)) } }
            val zoom = take(Regex("zoom(?: in)?(?: to)? ?(\\d+(?:\\.\\d+)?) ?(?:x|times)?(?= )")) ?: take(Regex("(\\d+(?:\\.\\d+)?) ?x(?: zoom)?(?= )"))
            if (zoom != null) add(Command.Zoom(zoom.groupValues[1].toFloat()))
            else if (take(Regex(" zoom out ")) != null) add(Command.Zoom(1f))
            else if (take(Regex(" (?:zoom in|zoom|closer) ")) != null) add(Command.Zoom(2f))
            val wait = take(Regex("(?:in|after) (\\d+) ?(?:seconds|second|secs|sec|s)(?= )")) ?: take(Regex("(\\d+) ?(?:seconds|second|secs|sec|s)(?: baad| nantara| later)?(?= )"))

            val words = text.trim().split(' ').toSet()
            val on = words.none { it in off }
            val amount = if (words.any { it in little }) .2f else if (words.any { it in lots }) .7f else .4f
            text = text.split(' ').joinToString(" ", transform = ::spell)
            for ((phrase, rule) in rules) {
                val at = text.indexOf(" $phrase ")
                if (at < 0) continue
                text = text.replaceRange(at, at + phrase.length + 2, " ")
                // Phrases such as "no effects" or "less colour" already say it themselves.
                val own = phrase.split(' ').any { it in off }
                rule.make(on || own, amount).forEach(::add)
            }
            if (wait != null) {
                val s = wait.groupValues[1].toInt().coerceIn(1, 30)
                if (out[Command.Stop::class] == null) add(Command.Record(s))
            }
        }
        // Clear first, then set, and start recording only once everything else is in place.
        return out.values.sortedBy { when (it) { Command.Reset, Command.Auto, Command.Clean -> 0; is Command.Flip -> 1; is Command.Record -> 3; else -> 2 } }
    }

    fun describe(c: Command): String = when (c) {
        is Command.SetLook -> if (c.look == null) "look follows the place" else "${c.look.label} look"
        is Command.SetLight -> if (c.style == null) "lighting off" else "${c.style.label} light"
        is Command.SetShot -> if (c.shot == null) "guide off" else "guide for ${c.shot.label.lowercase()}"
        is Command.SetPlan -> "${c.plan.label} shot plan"
        is Command.SetEffect -> if (c.effect == null) "effects off" else c.effect.label
        is Command.Change -> "${c.kind.label.lowercase()} ${if (c.by > 0) "up" else "down"}"
        is Command.Fps -> "${c.fps} fps"
        is Command.Resolution -> c.res.label
        is Command.Zoom -> "zoom ${if (c.ratio % 1 == 0f) c.ratio.toInt() else c.ratio}×"
        is Command.Flip -> when (c.front) { true -> "front camera"; false -> "back camera"; null -> "other camera" }
        is Command.Torch -> if (c.on) "torch on" else "torch off"
        is Command.Steady -> if (c.on) "steady video on" else "steady video off"
        is Command.Level -> if (c.on) "horizon lock on" else "horizon lock off"
        is Command.Hdr -> if (c.on) "HDR on" else "HDR off"
        is Command.Record -> if (c.delaySeconds > 0) "recording in ${c.delaySeconds} s" else "recording"
        is Command.Set -> "${c.option.label} ${if (c.on) "on" else "off"}"
        is Command.Bitrate -> "${c.tier.label.lowercase()} detail"
        is Command.File -> "${c.codec.label} file"
        is Command.White -> "white balance ${c.wb.label}"
        is Command.Iso -> if (c.iso == null) "automatic ISO" else "ISO ${c.iso}"
        is Command.Shutter -> if (c.ns == null) "automatic shutter" else "shutter 1/${Math.round(1e9 / c.ns)}"
        is Command.Pause -> if (c.on) "paused" else "recording again"
        Command.NoFlicker -> "lamp flicker control on"
        Command.Clean -> "cleanest picture, nothing added"
        Command.Stop -> "stopped"
        Command.Auto -> "automatic settings"
        Command.Reset -> "effects and lighting cleared"
    }
}
