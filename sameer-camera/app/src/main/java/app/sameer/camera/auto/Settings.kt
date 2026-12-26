package app.sameer.camera.auto

enum class Res(val label: String, val width: Int, val height: Int) {
    UHD("4K", 3840, 2160), FHD("1080p", 1920, 1080), HD("720p", 1280, 720)
}

enum class BitrateTier(val label: String, val scale: Double) {
    STANDARD("Standard", 0.6), HIGH("High", 1.0), MAX("Max", 1.5)
}

/** One concrete way to configure the camera for a clip. */
data class RecordingPlan(
    val res: Res = Res.UHD,
    val fps: Int = 30,
    val hdr: Boolean = false,
    val stabilize: Boolean = true,
) {
    /** Target for HEVC, in bits/s. About 100 Mbps at 4K30. The encoder may clamp it. */
    fun bitrate(tier: BitrateTier): Int {
        val base = when (res) { Res.UHD -> 100.0; Res.FHD -> 40.0; Res.HD -> 18.0 }
        val fpsScale = if (fps > 30) 1.5 else 1.0
        val hdrScale = if (hdr) 1.2 else 1.0
        return (base * fpsScale * hdrScale * tier.scale * 1_000_000).toInt()
    }

    /**
     * This plan followed by progressively simpler ones. Phones often support each feature alone
     * but not all of them together, so the camera uses the first entry the phone accepts.
     * Resolution is the last thing given up.
     */
    fun fallbacks(): List<RecordingPlan> {
        val out = LinkedHashSet<RecordingPlan>()
        for (r in Res.entries.filter { it.ordinal >= res.ordinal }) {
            for (f in listOf(fps, 30).distinct()) {
                if (f > fps) continue
                val hdrs = if (hdr) listOf(true, false) else listOf(false)
                val stabs = if (stabilize) listOf(true, false) else listOf(false)
                for (h in hdrs) for (s in stabs) out += RecordingPlan(r, f, h, s)
            }
        }
        return out.toList()
    }
}
