package app.sameer.camera.camera

import android.content.Context
import app.sameer.camera.auto.BitrateTier
import app.sameer.camera.auto.Look
import app.sameer.camera.auto.Res

class PrefsStore(context: Context) {
    private val sp = context.getSharedPreferences("camera", Context.MODE_PRIVATE)

    private inline fun <reified T : Enum<T>> read(key: String): T? =
        sp.getString(key, null)?.let { v -> enumValues<T>().firstOrNull { it.name == v } }

    /** Version 1.1 and earlier kept only a look the user had picked, under "look". */
    private fun look(d: Prefs): Look? = if (sp.getString("colour", null) == MATCH) null else read<Look>("colour") ?: read<Look>("look") ?: d.look

    fun load(): Prefs = Prefs().let { d ->
        Prefs(
            sp.getBoolean("auto", d.auto), read<Res>("res"), sp.getInt("fps", 0).takeIf { it > 0 },
            read<Codec>("codec") ?: d.codec, read<BitrateTier>("bitrate") ?: d.bitrate,
            sp.getBoolean("hdr", d.hdr), sp.getBoolean("stabilize", d.stabilize), sp.getBoolean("horizon", d.horizonLock),
            sp.getBoolean("lockWb", d.lockWbOnRecord), look(d), sp.getBoolean("grid", d.grid),
            sp.getBoolean("zebra", d.zebra), sp.getBoolean("peaking", d.peaking), sp.getBoolean("falseColor", d.falseColor),
            read<Scope>("scope") ?: d.scope, sp.getBoolean("filmMotion", d.filmMotion), sp.getBoolean("volumeKey", d.volumeKey),
            sp.getBoolean("crisp", d.crisp), sp.getBoolean("prompter", d.prompter), read<LampFix>("lampFix") ?: d.lampFix, sp.getBoolean("coach", d.coach), sp.getInt("countdown", d.countdown),
            sp.getString("script", d.script)!!, sp.getFloat("scriptSpeed", d.scriptSpeed),
        )
    }

    fun save(p: Prefs) = sp.edit().run {
        putBoolean("auto", p.auto); putString("res", p.res?.name); putInt("fps", p.fps ?: 0)
        putString("codec", p.codec.name); putString("bitrate", p.bitrate.name)
        putBoolean("hdr", p.hdr); putBoolean("stabilize", p.stabilize); putBoolean("horizon", p.horizonLock)
        putBoolean("lockWb", p.lockWbOnRecord); putString("colour", p.look?.name ?: MATCH); putBoolean("grid", p.grid)
        putBoolean("zebra", p.zebra); putBoolean("peaking", p.peaking); putBoolean("falseColor", p.falseColor)
        putString("scope", p.scope.name); putBoolean("filmMotion", p.filmMotion); putBoolean("volumeKey", p.volumeKey)
        putBoolean("crisp", p.crisp); putBoolean("prompter", p.prompter); putString("lampFix", p.lampFix.name); putBoolean("coach", p.coach); putInt("countdown", p.countdown)
        putString("script", p.script); putFloat("scriptSpeed", p.scriptSpeed); apply()
    }

    private companion object { const val MATCH = "MATCH" }
}
