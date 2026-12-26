package app.sameer.camera.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics as CC
import android.hardware.camera2.CameraManager
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.util.Size

/** Reads a finished file and says what was really recorded, since phones don't always deliver what they promise. */
fun checkClip(context: Context, uri: Uri): String? = runCatching {
    val ex = MediaExtractor()
    try {
        ex.setDataSource(context, uri, null)
        val f = (0 until ex.trackCount).map { ex.getTrackFormat(it) }
            .first { it.getString(MediaFormat.KEY_MIME)!!.startsWith("video/") }
        fun int(k: String) = if (f.containsKey(k)) runCatching { f.getInteger(k) }.getOrNull() else null
        val short = minOf(int(MediaFormat.KEY_WIDTH)!!, int(MediaFormat.KEY_HEIGHT)!!)
        val us = f.getLong(MediaFormat.KEY_DURATION)
        val bytes = context.contentResolver.openFileDescriptor(uri, "r")!!.use { it.statSize }
        val hevc = f.getString(MediaFormat.KEY_MIME) == "video/hevc"
        val tenBit = hevc && int(MediaFormat.KEY_PROFILE) in
            listOf(CodecProfileLevel.HEVCProfileMain10, CodecProfileLevel.HEVCProfileMain10HDR10)
        listOfNotNull(
            if (short >= 2160) "4K" else "${short}p",
            int(MediaFormat.KEY_FRAME_RATE)?.let { "$it fps" },
            "${bytes * 8 / maxOf(1, us)} Mbps",
            if (hevc) "H.265" else "H.264",
            if (tenBit) "10-bit" else null,
        ).joinToString(" · ")
    } finally { ex.release() }
}.getOrNull()

/** Everything this phone's maker lets other camera apps use. */
fun phoneReport(context: Context): String = buildString {
    appendLine("Sameer Camera phone report")
    appendLine("${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
    val cm = context.getSystemService(CameraManager::class.java)
    for (id in cm.cameraIdList) runCatching {
        val c = cm.getCameraCharacteristics(id)
        val caps = c[CC.REQUEST_AVAILABLE_CAPABILITIES]?.toSet().orEmpty()
        val level = when (c[CC.INFO_SUPPORTED_HARDWARE_LEVEL]) {
            0 -> "LIMITED"; 1 -> "FULL"; 2 -> "LEGACY"; 3 -> "LEVEL_3"; 4 -> "EXTERNAL"; else -> "?"
        }
        val map = c[CC.SCALER_STREAM_CONFIGURATION_MAP]
        appendLine()
        appendLine("Camera $id ${if (c[CC.LENS_FACING] == 0) "front" else "back"} · control level $level")
        appendLine("Focal length ${c[CC.LENS_INFO_AVAILABLE_FOCAL_LENGTHS]?.joinToString()} mm · f/${c[CC.LENS_INFO_AVAILABLE_APERTURES]?.joinToString()}")
        appendLine("Zoom ${if (Build.VERSION.SDK_INT >= 30) c[CC.CONTROL_ZOOM_RATIO_RANGE] else c[CC.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM]}")
        appendLine("Frame rates ${c[CC.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES]?.joinToString()}")
        appendLine("4K video ${map?.getOutputSizes(android.media.MediaRecorder::class.java)?.contains(Size(3840, 2160))}")
        appendLine("Slow motion ${runCatching { map?.highSpeedVideoSizes?.joinToString { s -> "$s@${map.getHighSpeedVideoFpsRangesFor(s).maxOf { it.upper }}" } }.getOrNull()}")
        appendLine("Manual exposure ${1 in caps} · colour control ${2 in caps} · RAW ${3 in caps} · 10-bit ${18 in caps}")
        appendLine("ISO ${c[CC.SENSOR_INFO_SENSITIVITY_RANGE]} · shutter ${c[CC.SENSOR_INFO_EXPOSURE_TIME_RANGE]} ns")
        appendLine("Stabilization modes: video ${c[CC.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES]?.toList()} · optical ${c[CC.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION]?.toList()}")
        appendLine("Sharpening modes ${c[CC.EDGE_AVAILABLE_EDGE_MODES]?.toList()} · noise reduction ${c[CC.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES]?.toList()} · tone ${c[CC.TONEMAP_AVAILABLE_TONE_MAP_MODES]?.toList()}")
        appendLine("Physical lenses ${c.physicalCameraIds}")
    }.onFailure { appendLine("Camera $id: ${it.message}") }
}
