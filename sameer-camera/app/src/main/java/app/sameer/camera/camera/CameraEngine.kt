@file:androidx.annotation.OptIn(ExperimentalCamera2Interop::class)

package app.sameer.camera.camera

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics as CC
import android.hardware.camera2.CameraMetadata as CM
import android.hardware.camera2.CaptureRequest as CR
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.ColorSpaceTransform
import android.hardware.camera2.params.RggbChannelVector
import android.hardware.camera2.params.TonemapCurve
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.MediaStore
import android.telephony.TelephonyManager
import android.util.Log
import android.util.Range
import android.view.OrientationEventListener
import android.view.Surface
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState as XState
import androidx.camera.core.DynamicRange
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.Preview
import androidx.camera.core.SessionConfig
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapabilities
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.sameer.camera.auto.*
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Runs the camera: chooses settings, applies controls, watches the scene and records. Main thread only. */
class CameraEngine(private val activity: Activity, private val owner: LifecycleOwner) : CameraActions, SensorEventListener {
    val preview = PreviewView(activity).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE // allows fast frame reads for the scene analysis
        scaleType = PreviewView.ScaleType.FIT_CENTER
    }
    private val store = PrefsStore(activity)
    private val _state = MutableStateFlow(CameraState(prefs = store.load()))
    val state: StateFlow<CameraState> = _state
    private val s get() = _state.value

    private val main = ContextCompat.getMainExecutor(activity)
    private val renderer = LightRenderer(activity.applicationContext)
    private var effect = newEffect()
    private lateinit var provider: ProcessCameraProvider
    private var camera: Camera? = null
    private var video: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var infos: Map<String, CameraInfo> = emptyMap()

    private val analyzer = SceneAnalyzer()
    private val director = AutoDirector()
    private val moodReader = MoodReader()
    private var wanted = RecordingPlan()
    /** Combinations that this phone accepted and then failed to run. */
    private val broken = HashSet<Pair<String, RecordingPlan>>()
    private var usesEffect = false
    /** This lens can't run the light effect, so don't keep trying. */
    private var effectBroken = false
    private var faceMisses = 0
    private var evIndex = 0
    private var wbLocked = false
    private var filmHeld = false
    private var boosted = false
    private var meteredFace: FaceBox? = null
    private var focusHeldUntil = 0L
    private var pitch = 0f
    private var lastFacts: String? = null
    private var motion = Motion()
    private val gravity = floatArrayOf(0f, 9.81f, 0f)
    private var rotation = Surface.ROTATION_0
    private var zoomJob: Job? = null
    private var rackJob: Job? = null
    private var countdownJob: Job? = null

    private val steady = SteadyLight()
    private val localHz = activity.getSystemService(TelephonyManager::class.java).let { phone ->
        Lamps.hz(listOf(phone?.networkCountryIso, phone?.simCountryIso, regionOfClock(), Locale.getDefault().country))
    }
    private val mainsHz get() = when (s.prefs.lampFix) { LampFix.AUTO -> localHz; LampFix.HZ50 -> 50; LampFix.HZ60 -> 60 }

    /** Country of the phone's time zone, for tablets and phones without a SIM. */
    private fun regionOfClock() = runCatching { android.icu.util.TimeZone.getRegion(java.util.TimeZone.getDefault().id) }.getOrNull()?.takeIf { it.length == 2 }

    // Written on the camera thread.
    @Volatile private var result: TotalCaptureResult? = null
    private var baseGains: RggbChannelVector? = null
    private var baseTransform: ColorSpaceTransform? = null

    private val faces: FaceDetector = FaceDetection.getClient(
        FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST).setMinFaceSize(.08f).build(),
    )
    private val sensors = activity.getSystemService(SensorManager::class.java)
    private val power = activity.getSystemService(PowerManager::class.java)
    private val orientation = object : OrientationEventListener(activity) {
        override fun onOrientationChanged(deg: Int) {
            if (deg == ORIENTATION_UNKNOWN || recording != null) return
            rotation = when (deg) {
                in 60..120 -> Surface.ROTATION_270
                in 150..210 -> Surface.ROTATION_180
                in 240..300 -> Surface.ROTATION_90
                in 0..30, in 330..359 -> Surface.ROTATION_0
                else -> return
            }
            if (s.quarter == rotation) return
            video?.targetRotation = rotation
            meteredFace = null; analyzer.reset()
            _state.update { it.copy(quarter = rotation) }
            pushLight()
        }
    }

    /** Call once; the engine then follows the owner's lifecycle by itself. */
    @SuppressLint("RepeatOnLifecycleWrongUsage") // the activity creates and starts it only once
    fun start() {
        owner.lifecycleScope.launch {
            provider = try { ProcessCameraProvider.awaitInstance(activity) } catch (e: Exception) {
                Log.e(TAG, "No camera", e); say("The camera could not be opened. Restart the phone and try again."); return@launch
            }
            findLenses()
            val first = s.lenses.firstOrNull { !it.front } ?: s.lenses.firstOrNull()
            if (first == null) { say("No camera was found on this phone."); return@launch }
            open(first)
            owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                sensors.getDefaultSensor(Sensor.TYPE_GRAVITY)?.let { sensors.registerListener(this@CameraEngine, it, SensorManager.SENSOR_DELAY_GAME) }
                sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { sensors.registerListener(this@CameraEngine, it, SensorManager.SENSOR_DELAY_GAME) }
                orientation.enable()
                try { watchScene() } finally { sensors.unregisterListener(this@CameraEngine); orientation.disable() }
            }
        }
    }

    fun close() { recording?.stop(); faces.close(); renderer.release() }

    // ---- Opening the camera ----

    private fun findLenses() {
        infos = provider.availableCameraInfos.associateBy { Camera2CameraInfo.from(it).cameraId }
        val back = infos.filter { it.value.lensFacing == CameraSelector.LENS_FACING_BACK }
        val default = runCatching { Camera2CameraInfo.from(provider.getCameraInfo(CameraSelector.DEFAULT_BACK_CAMERA)).cameraId }.getOrNull()
        val lenses = back.map { (id, info) ->
            val r = info.intrinsicZoomRatio
            Lens(id, if (id == default) "Main" else if (r < 1f) "Wide" else if (r > 1.2f) "Tele" else "Lens $id", false)
        }.sortedBy { it.id != default } + infos.filter { it.value.lensFacing == CameraSelector.LENS_FACING_FRONT }
            .map { (id, _) -> Lens(id, "Front", true) }
        _state.update { it.copy(lenses = lenses) }
    }

    private fun videoCaps(info: CameraInfo): VideoCapabilities =
        runCatching { Recorder.getVideoCapabilities(info, s.prefs.codec.mime) }.getOrNull() ?: Recorder.getVideoCapabilities(info)

    private fun open(lens: Lens) {
        val info = infos.getValue(lens.id)
        val c2 = Camera2CameraInfo.from(info)
        val vc = videoCaps(info)
        val sdr = vc.getSupportedQualities(DynamicRange.SDR)
        val abilities = c2.getCameraCharacteristic(CC.REQUEST_AVAILABLE_CAPABILITIES)?.toSet().orEmpty()
        val manualExposure = CM.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR in abilities
        val limits = PhoneLimits(
            iso = c2.getCameraCharacteristic(CC.SENSOR_INFO_SENSITIVITY_RANGE)?.takeIf { manualExposure }?.let { it.lower..it.upper },
            shutterNs = c2.getCameraCharacteristic(CC.SENSOR_INFO_EXPOSURE_TIME_RANGE)?.takeIf { manualExposure }?.let { it.lower..it.upper },
            nearFocus = c2.getCameraCharacteristic(CC.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f,
            evRange = info.exposureState.exposureCompensationRange.let { it.lower..it.upper },
            evStep = info.exposureState.exposureCompensationStep.toFloat(),
            colorControl = CM.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING in abilities &&
                c2.getCameraCharacteristic(CC.TONEMAP_AVAILABLE_TONE_MAP_MODES)?.contains(CM.TONEMAP_MODE_CONTRAST_CURVE) == true,
            fps = listOf(24, 25, 30, 60).filter { f -> info.supportedFrameRateRanges.any { it.upper == f } }.toSet(),
            resolutions = Res.entries.filter { quality(it) in sdr }.toSet(),
            hdr = DynamicRange.HLG_10_BIT in vc.supportedDynamicRanges,
            shutterPriority = Build.VERSION.SDK_INT >= 36 && manualExposure &&
                c2.getCameraCharacteristic(CC.CONTROL_AE_AVAILABLE_PRIORITY_MODES)?.contains(CM.CONTROL_AE_PRIORITY_MODE_SENSOR_EXPOSURE_TIME_PRIORITY) == true,
            stabilization = vc.isStabilizationSupported,
            torchLevels = info.maxTorchStrengthLevel,
            hasTorch = info.hasFlashUnit(),
            zoom = info.zoomState.value?.let { it.minZoomRatio..it.maxZoomRatio } ?: 1f..1f,
        )
        analyzer.reset(); director.reset(); moodReader.reset(); steady.release(); evIndex = 0; filmHeld = false; meteredFace = null; focusHeldUntil = 0; result = null
        rackJob?.cancel(); zoomJob?.cancel()
        if (effectBroken) { effectBroken = false; effect = newEffect() }
        _state.update { it.copy(lens = lens, limits = limits, manual = Manual(), zoom = 1f, torch = false, focusLocked = false, mood = null) }
        bind(planFrom(RecordingPlan(stabilize = true)))
    }

    /** The automatic choice, with anything the user has fixed taking priority. */
    private fun planFrom(auto: RecordingPlan): RecordingPlan {
        val p = s.prefs; val l = s.limits
        val best = l.resolutions.minByOrNull { it.ordinal } ?: Res.HD
        val res = p.res?.takeIf { it in l.resolutions } ?: if (p.auto && auto.res in l.resolutions) auto.res else best
        val fps = p.fps?.takeIf { it in l.fps } ?: if (p.auto) auto.fps else 30
        // Live lighting works on standard video, so it switches HDR off.
        val hdr = l.hdr && p.hdr && !needsEffect() && s.look == Look.NATURAL && (!p.auto || auto.hdr)
        return RecordingPlan(res, fps, hdr, p.stabilize && l.stabilization)
    }

    private fun needsEffect() =
        !effectBroken && (s.light != null || s.effect != null || s.adjust != Adjust() || s.prefs.horizonLock || (!s.limits.colorControl && s.look != Look.NATURAL))

    private fun quality(r: Res) = when (r) { Res.UHD -> Quality.UHD; Res.FHD -> Quality.FHD; Res.HD -> Quality.HD }

    private fun newEffect() = LightEffect(renderer) { e ->
        Log.e(TAG, "Light effect failed", e)
        main.execute { dropEffect() }
    }

    private fun dropEffect() {
        if (effectBroken) return
        effectBroken = true
        if (s.light != null || s.effect != null || s.adjust != Adjust() || s.prefs.horizonLock) say("Live lighting, effects and horizon lock don't work on this lens, so they are off.")
        _state.update { it.copy(light = null, effect = null, adjust = Adjust(), prefs = it.prefs.copy(horizonLock = false)) }
        if (recording == null) bind(wanted)
    }

    private fun bind(plan: RecordingPlan) {
        if (!::provider.isInitialized || recording != null) return
        val lens = s.lens ?: return
        val info = infos.getValue(lens.id)
        wanted = plan
        usesEffect = needsEffect()
        pushLight()
        for (p in plan.fallbacks()) {
            if (p.res !in s.limits.resolutions && p.res != Res.HD) continue
            if (lens.id to p in broken) continue
            val v = videoUseCase(p, info)
            val view = previewUseCase()
            val session = SessionConfig.Builder(listOf(view, v)).apply {
                // A fixed range stops the phone from silently dropping frames in dim light.
                info.supportedFrameRateRanges.filter { it.upper == p.fps }.maxByOrNull { it.lower }?.let { setFrameRateRange(it) }
                if (usesEffect) addEffect(effect)
            }.build()
            if (runCatching { info.isSessionConfigSupported(session) }.getOrDefault(true).not()) continue
            val cam = try {
                provider.unbindAll()
                provider.bindToLifecycle(owner, info.cameraSelector, session)
            } catch (e: IllegalArgumentException) { Log.w(TAG, "Not supported: $p", e); continue }
            catch (e: IllegalStateException) { Log.w(TAG, "Not supported: $p", e); continue }
            camera = cam; video = v; boosted = false
            _state.update { it.copy(plan = p) }
            watchErrors(cam, lens, p)
            cam.cameraInfo.zoomState.removeObservers(owner)
            cam.cameraInfo.zoomState.observe(owner) { z ->
                if (camera === cam && z != null) _state.update { it.copy(zoom = z.zoomRatio, limits = it.limits.copy(zoom = z.minZoomRatio..z.maxZoomRatio)) }
            }
            if (s.zoom != 1f) cam.cameraControl.setZoomRatio(s.zoom)
            if (s.torch) cam.cameraControl.enableTorch(true)
            applyControls(); applyEv(); updateStorage()
            return
        }
        if (usesEffect) dropEffect() else say("This camera can't record video here. Try another lens.")
    }

    private fun watchErrors(cam: Camera, lens: Lens, p: RecordingPlan) {
        cam.cameraInfo.cameraState.removeObservers(owner)
        cam.cameraInfo.cameraState.observe(owner) { st ->
            if (camera !== cam || recording != null) return@observe
            when (st.error?.code) {
                XState.ERROR_STREAM_CONFIG -> if (broken.add(lens.id to p)) main.execute { bind(wanted) }
                XState.ERROR_CAMERA_IN_USE, XState.ERROR_MAX_CAMERAS_IN_USE -> say("Another app is using the camera. Close it to continue.")
                XState.ERROR_CAMERA_DISABLED -> say("The camera is turned off in your phone's privacy settings.")
                XState.ERROR_CAMERA_FATAL_ERROR -> say("The camera stopped responding. Restart the phone if this continues.")
            }
        }
    }

    private fun previewUseCase(): Preview {
        val b = Preview.Builder().setResolutionSelector(
            ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY).build(),
        )
        Camera2Interop.Extender(b).setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(session: CameraCaptureSession, request: CR, r: TotalCaptureResult) { result = r }
        })
        return b.build().also { it.surfaceProvider = preview.surfaceProvider }
    }

    private fun videoUseCase(p: RecordingPlan, info: CameraInfo): VideoCapture<Recorder> {
        val q = quality(p.res)
        val recorder = Recorder.Builder()
            .setQualitySelector(QualitySelector.from(q, FallbackStrategy.lowerQualityOrHigherThan(q)))
            .setTargetVideoEncodingBitRate(p.bitrate(s.prefs.bitrate))
            .setTargetAudioEncodingBitRate(256_000)
        // H.264 can't carry this HDR format, so HDR is always H.265.
        val codec = if (p.hdr) Codec.HEVC else s.prefs.codec
        val works = runCatching { Recorder.getVideoCapabilities(info, codec.mime)?.getSupportedQualities(if (p.hdr) DynamicRange.HLG_10_BIT else DynamicRange.SDR)?.contains(q) }.getOrNull()
        if (works == true) recorder.setVideoMimeType(codec.mime)
        return VideoCapture.Builder(recorder.build())
            .setDynamicRange(if (p.hdr) DynamicRange.HLG_10_BIT else DynamicRange.SDR)
            .setVideoStabilizationEnabled(p.stabilize)
            .setTargetRotation(rotation)
            .build()
    }

    // ---- Controls ----

    private fun applyControls() {
        val cam = camera ?: return
        val c2 = Camera2CameraInfo.from(cam.cameraInfo)
        val m = s.manual
        val o = CaptureRequestOptions.Builder()
        fun has(key: CC.Key<IntArray>, mode: Int) = c2.getCameraCharacteristic(key)?.contains(mode) == true

        // FAST is the most sharpening and noise reduction that never costs frames.
        val edge = if (s.prefs.crisp) CM.EDGE_MODE_FAST else CM.EDGE_MODE_OFF
        if (has(CC.EDGE_AVAILABLE_EDGE_MODES, edge)) o.setCaptureRequestOption(CR.EDGE_MODE, edge)
        if (has(CC.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES, CM.NOISE_REDUCTION_MODE_FAST)) {
            o.setCaptureRequestOption(CR.NOISE_REDUCTION_MODE, CM.NOISE_REDUCTION_MODE_FAST)
        }
        val mains = if (mainsHz == 60) CM.CONTROL_AE_ANTIBANDING_MODE_60HZ else CM.CONTROL_AE_ANTIBANDING_MODE_50HZ
        val anyMains = CM.CONTROL_AE_ANTIBANDING_MODE_AUTO
        if (has(CC.CONTROL_AE_AVAILABLE_ANTIBANDING_MODES, mains)) o.setCaptureRequestOption(CR.CONTROL_AE_ANTIBANDING_MODE, mains)
        else if (has(CC.CONTROL_AE_AVAILABLE_ANTIBANDING_MODES, anyMains)) o.setCaptureRequestOption(CR.CONTROL_AE_ANTIBANDING_MODE, anyMains)

        if (s.limits.colorControl && !s.plan.hdr && s.look != Look.NATURAL) {
            val n = (c2.getCameraCharacteristic(CC.TONEMAP_MAX_CURVE_POINTS) ?: 64).coerceIn(16, 64)
            o.setCaptureRequestOption(CR.TONEMAP_MODE, CM.TONEMAP_MODE_CONTRAST_CURVE)
            o.setCaptureRequestOption(CR.TONEMAP_CURVE, TonemapCurve(s.look.curve(0, n)!!, s.look.curve(1, n)!!, s.look.curve(2, n)!!))
        }

        val lamp = steady.setting
        val iso = m.iso ?: lamp?.iso; val shutter = m.shutterNs ?: lamp?.shutterNs
        if (iso != null && shutter != null) {
            o.setCaptureRequestOption(CR.CONTROL_AE_MODE, CM.CONTROL_AE_MODE_OFF)
            o.setCaptureRequestOption(CR.SENSOR_SENSITIVITY, iso)
            o.setCaptureRequestOption(CR.SENSOR_EXPOSURE_TIME, shutter)
            o.setCaptureRequestOption(CR.SENSOR_FRAME_DURATION, 1_000_000_000L / s.plan.fps)
        } else if (filmHeld && Build.VERSION.SDK_INT >= 36) {
            o.setCaptureRequestOption(CR.CONTROL_AE_PRIORITY_MODE, CM.CONTROL_AE_PRIORITY_MODE_SENSOR_EXPOSURE_TIME_PRIORITY)
            o.setCaptureRequestOption(CR.SENSOR_EXPOSURE_TIME, Film.shutterNs(s.plan.fps, mainsHz))
        }
        m.focus?.let {
            o.setCaptureRequestOption(CR.CONTROL_AF_MODE, CM.CONTROL_AF_MODE_OFF)
            o.setCaptureRequestOption(CR.LENS_FOCUS_DISTANCE, it)
        }

        val gains = baseGains; val transform = baseTransform
        if (m.warmth != 0f && s.limits.colorControl && gains != null && transform != null) {
            val k = 2f.pow(m.warmth * .5f)
            o.setCaptureRequestOption(CR.CONTROL_AWB_MODE, CM.CONTROL_AWB_MODE_OFF)
            o.setCaptureRequestOption(CR.COLOR_CORRECTION_MODE, CM.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
            o.setCaptureRequestOption(CR.COLOR_CORRECTION_TRANSFORM, transform)
            o.setCaptureRequestOption(CR.COLOR_CORRECTION_GAINS, RggbChannelVector(gains.red * k, gains.greenEven, gains.greenOdd, gains.blue / k))
        } else {
            val mode = when (m.wb) {
                WhiteBalance.INCANDESCENT -> CM.CONTROL_AWB_MODE_INCANDESCENT
                WhiteBalance.FLUORESCENT -> CM.CONTROL_AWB_MODE_FLUORESCENT
                WhiteBalance.DAYLIGHT -> CM.CONTROL_AWB_MODE_DAYLIGHT
                WhiteBalance.CLOUDY -> CM.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
                else -> null
            }
            if (mode != null && has(CC.CONTROL_AWB_AVAILABLE_MODES, mode)) o.setCaptureRequestOption(CR.CONTROL_AWB_MODE, mode)
            if (m.wb == WhiteBalance.LOCK || wbLocked) o.setCaptureRequestOption(CR.CONTROL_AWB_LOCK, true)
        }
        Camera2CameraControl.from(cam.cameraControl).setCaptureRequestOptions(o.build())
    }

    private fun applyEv() {
        val r = s.limits.evRange
        if (s.manual.iso == null && steady.setting == null && r.first < r.last) {
            val v = (if (s.manual.ev != 0) s.manual.ev else evIndex).coerceIn(r)
            camera?.cameraControl?.setExposureCompensationIndex(v)
        }
    }

    private fun pushLight() {
        val st = s
        renderer.state = LightState(
            st.light, st.lightStrength, if (st.limits.colorControl) Look.NATURAL else st.look,
            st.live.face, st.prefs.horizonLock, renderer.state.rollDegrees, st.lens?.front == true, st.quarter, st.effect, st.adjust,
        )
    }

    /** Applies a change, restarting the preview only when the camera setup itself is different. */
    private fun refresh() {
        val p = planFrom(wanted)
        if (recording == null && (p != wanted || needsEffect() != usesEffect)) bind(p) else { pushLight(); applyControls(); applyEv() }
    }

    override fun prefs(change: (Prefs) -> Prefs) {
        val old = s.prefs; val new = change(old)
        val restart = listOf<(Prefs) -> Any?>(Prefs::auto, Prefs::res, Prefs::fps, Prefs::codec, Prefs::bitrate, Prefs::hdr, Prefs::stabilize, Prefs::horizonLock)
            .any { it(old) != it(new) }
        if (recording != null && restart) { say("Stop recording to change this."); return }
        _state.update { it.copy(prefs = new) }
        store.save(new)
        if (!new.auto || !new.filmMotion) filmHeld = false
        if (!new.auto || old.lampFix != new.lampFix) steady.release()
        if (old.auto != new.auto && !new.auto) { evIndex = 0; director.reset() }
        if (restart) bind(planFrom(if (new.auto) wanted else RecordingPlan())) else refresh()
    }

    override fun manual(change: (Manual) -> Manual) {
        val old = s.manual; var m = change(old)
        val r = result
        // ISO and shutter only work as a pair, so the untouched one starts from what auto exposure chose.
        if ((m.iso == null) != (m.shutterNs == null)) {
            m = if (old.iso != null && old.shutterNs != null) m.copy(iso = null, shutterNs = null)
            else m.copy(iso = m.iso ?: r?.get(CaptureResult.SENSOR_SENSITIVITY) ?: 200, shutterNs = m.shutterNs ?: r?.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: Film.shutterNs(s.plan.fps, mainsHz))
        }
        s.limits.iso?.let { l -> m = m.copy(iso = m.iso?.coerceIn(l)) }
        s.limits.shutterNs?.let { l -> m = m.copy(shutterNs = m.shutterNs?.coerceIn(l.first, minOf(l.last, 1_000_000_000L / s.plan.fps))) }
        if (old.warmth == 0f && m.warmth != 0f) {
            baseGains = r?.get(CaptureResult.COLOR_CORRECTION_GAINS); baseTransform = r?.get(CaptureResult.COLOR_CORRECTION_TRANSFORM)
        }
        if (old.wb != m.wb) m = m.copy(warmth = 0f)
        if (m.focus != old.focus) _state.update { it.copy(focusLocked = false) }
        if (m.iso != null) steady.release()
        _state.update { it.copy(manual = m) }
        applyControls(); applyEv()
    }

    override fun filmShutter() {
        val target = Film.shutterNs(s.plan.fps, mainsHz)
        val iso = s.manual.iso ?: result?.get(CaptureResult.SENSOR_SENSITIVITY) ?: return
        val ns = s.manual.shutterNs ?: result?.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: return
        val need = Film.isoFor(iso, ns, target)
        manual { it.copy(iso = need, shutterNs = target) }
        s.limits.iso?.let { l -> Film.ndNeeded(need, l.first)?.let { say("Too bright for film-style blur. Fit an $it filter, or go back to auto exposure.") } }
    }

    override fun zoom(ratio: Float, smooth: Boolean) {
        val target = ratio.coerceIn(s.limits.zoom); val from = s.zoom
        zoomJob?.cancel()
        val control = camera?.cameraControl ?: return
        if (!smooth) { control.setZoomRatio(target); return }
        val steps = if (recording != null) 60 else 12 // a slow, even zoom while recording
        zoomJob = owner.lifecycleScope.launch {
            for (i in 1..steps) {
                val t = i / steps.toFloat(); val e = t * t * (3 - 2 * t)
                control.setZoomRatio(from * (target / from).pow(e)); delay(16)
            }
        }
    }

    override fun focusAt(x: Float, y: Float, lock: Boolean) {
        val cam = camera ?: return
        val point = preview.meteringPointFactory.createPoint(x * preview.width, y * preview.height)
        if (s.manual.focus != null) manual { it.copy(focus = null) }
        val a = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
        if (lock) a.disableAutoCancel() else a.setAutoCancelDuration(5, TimeUnit.SECONDS)
        focusHeldUntil = if (lock) Long.MAX_VALUE else System.currentTimeMillis() + 5000
        meteredFace = null
        cam.cameraControl.startFocusAndMetering(a.build())
        _state.update { it.copy(focusLocked = lock) }
    }

    override fun rackFocus() {
        val m = s.manual; val a = m.focusA ?: return; val b = m.focusB ?: return
        val from = m.focus ?: a; val to = if (abs(from - a) < abs(from - b)) b else a
        rackJob?.cancel()
        rackJob = owner.lifecycleScope.launch {
            for (i in 1..45) {
                val t = i / 45f; val e = t * t * (3 - 2 * t)
                manual { it.copy(focus = from + (to - from) * e) }; delay(22)
            }
        }
    }

    override fun light(style: LightStyle?, strength: Float) {
        if (style != null && !canDraw()) return
        _state.update { it.copy(light = style, lightStrength = strength) }
        refresh()
    }

    override fun effect(effect: Effect?) {
        if (effect != null && !canDraw()) return
        _state.update { it.copy(effect = effect) }
        refresh()
    }

    override fun adjust(adjust: Adjust) {
        if (adjust != Adjust() && !canDraw()) return
        _state.update { it.copy(adjust = adjust) }
        refresh()
    }

    override fun shot(shot: Shot?) = _state.update { it.copy(shot = shot, shotPlan = null, shotStep = 0, live = it.live.copy(tip = null)) }

    override fun shotPlan(plan: ShotPlan?) = _state.update { it.copy(shotPlan = plan, shotStep = 0, shot = plan?.shots?.first(), live = it.live.copy(tip = null)) }

    /** Moves a plan on once its shot is filmed. Returns what to tell the user, if anything. */
    private fun nextShot(): String? {
        val plan = s.shotPlan ?: return null
        val next = s.shotStep + 1
        if (next >= plan.shots.size) { shotPlan(null); return "${plan.label}: all ${plan.shots.size} shots done." }
        _state.update { it.copy(shotStep = next, shot = plan.shots[next]) }
        return "Next: ${plan.shots[next].label}."
    }

    /** Drawing on the video has to be set up before a clip starts. Once it is, it can change freely. */
    private fun canDraw(): Boolean {
        if (effectBroken) { say("Lighting and effects don't work on this lens."); return false }
        if (recording != null && !usesEffect) { say("Turn on the first light or effect before you record. Then you can change them during the clip."); return false }
        return true
    }

    override fun ask(request: String) {
        val commands = Assistant.understand(request)
        if (commands.isEmpty()) { say("I didn't get that. Say it in a few words, like \"video is blurry\", \"tube light flicker\" or \"warm cinematic look\"."); return }
        _state.update { it.copy(message = null) }
        val missed = commands.filterNot(::run)
        val done = commands - missed.toSet()
        // A warning raised while acting matters more than the summary.
        if (s.message == null) say(listOfNotNull(
            if (done.isEmpty()) null else "Done: " + done.joinToString(", ") { Assistant.describe(it) } + ".",
            if (missed.isEmpty()) null else "Not available here: " + missed.joinToString(", ") { Assistant.describe(it) } + ".",
        ).joinToString(" "))
    }

    /** Returns false when this phone or lens can't do it. */
    private fun run(c: Command): Boolean {
        val l = s.limits
        when (c) {
            is Command.SetLook -> prefs { it.copy(look = c.look) }
            is Command.SetLight -> light(c.style, .85f)
            is Command.SetShot -> shot(c.shot)
            is Command.SetPlan -> shotPlan(c.plan)
            is Command.SetEffect -> effect(c.effect)
            is Command.Change -> adjust(s.adjust.with(c.kind, s.adjust[c.kind] + c.by))
            is Command.Fps -> { if (c.fps !in l.fps) return false; prefs { it.copy(fps = c.fps) } }
            is Command.Resolution -> { if (c.res !in l.resolutions) return false; prefs { it.copy(res = c.res) } }
            is Command.Zoom -> { if (c.ratio < 1f && l.zoom.start >= 1f) return false; zoom(c.ratio, true) }
            is Command.Flip -> if (c.front == null || c.front != (s.lens?.front == true)) flip()
            is Command.Torch -> { if (!l.hasTorch) return false; if (s.torch != c.on) torch() }
            is Command.Steady -> { if (c.on && !l.stabilization) return false; prefs { it.copy(stabilize = c.on) } }
            is Command.Level -> { if (c.on && !canDraw()) return false; prefs { it.copy(horizonLock = c.on) } }
            is Command.Hdr -> { if (c.on && !l.hdr) return false; prefs { it.copy(hdr = c.on) } }
            is Command.Set -> {
                if (c.option == Option.FILM && c.on && !l.shutterPriority) return false
                prefs {
                    when (c.option) {
                        Option.CRISP -> it.copy(crisp = c.on); Option.GRID -> it.copy(grid = c.on); Option.ZEBRA -> it.copy(zebra = c.on)
                        Option.PEAKING -> it.copy(peaking = c.on); Option.PROMPTER -> it.copy(prompter = c.on); Option.COACH -> it.copy(coach = c.on)
                        Option.FILM -> it.copy(filmMotion = c.on); Option.HOLD_COLOUR -> it.copy(lockWbOnRecord = c.on)
                    }
                }
            }
            is Command.Bitrate -> prefs { it.copy(bitrate = c.tier) }
            is Command.File -> prefs { it.copy(codec = c.codec) }
            is Command.White -> manual { it.copy(wb = c.wb, warmth = 0f) }
            is Command.Iso -> { if (l.iso == null) return false; manual { if (c.iso == null) it.copy(iso = null, shutterNs = null) else it.copy(iso = c.iso) } }
            is Command.Shutter -> { if (l.shutterNs == null) return false; manual { if (c.ns == null) it.copy(iso = null, shutterNs = null) else it.copy(shutterNs = c.ns) } }
            is Command.Pause -> { if (recording == null) return false; if (s.paused != c.on) pause() }
            Command.NoFlicker -> {
                // A hand-set shutter would keep flickering, and 60 fps leaves too little light at safe speeds.
                manual { it.copy(iso = null, shutterNs = null) }
                prefs { it.copy(lampFix = if (localHz == 60) LampFix.HZ60 else LampFix.HZ50, fps = it.fps?.takeIf { f -> f <= 30 }) }
            }
            Command.Clean -> {
                light(null); effect(null); adjust(Adjust()); manual { Manual() }
                prefs { it.copy(auto = true, res = null, fps = null, look = Look.NATURAL, crisp = true, horizonLock = false, filmMotion = false, bitrate = maxOf(it.bitrate, BitrateTier.HIGH)) }
            }
            is Command.Record -> if (recording == null) countDown(c.delaySeconds)
            Command.Stop -> if (recording != null || countdownJob?.isActive == true) record()
            Command.Auto -> { manual { Manual() }; prefs { it.copy(auto = true, fps = null, res = null, look = Look.NATURAL) } }
            Command.Reset -> { light(null); effect(null); adjust(Adjust()); manual { Manual() }; prefs { it.copy(look = Look.NATURAL) } }
        }
        return true
    }

    override fun torch() {
        val on = !s.torch; val c = camera?.cameraControl ?: return
        c.enableTorch(on)
        _state.update { it.copy(torch = on) }
    }

    override fun screenLamp(kelvin: Int?) {
        _state.update { it.copy(screenLamp = kelvin) }
        activity.window.attributes = activity.window.attributes.apply { screenBrightness = if (kelvin == null) -1f else 1f }
    }

    override fun flip() {
        if (recording != null || countdownJob?.isActive == true) { say("Stop recording to switch cameras."); return }
        val front = s.lens?.front == true
        s.lenses.firstOrNull { it.front != front }?.let { open(it) }
    }

    override fun lens(lens: Lens) {
        if (recording != null) { say("Stop recording to switch lenses."); return }
        if (lens != s.lens) open(lens)
    }

    // ---- Watching the scene ----

    private suspend fun watchScene() {
        while (currentCoroutineContext().isActive) {
            val p = s.prefs
            val aids = p.zebra || p.peaking || p.falseColor
            preview.bitmap?.let { read(it, p) }
            delay(if (aids) 90 else 300)
        }
    }

    private suspend fun read(frame: Bitmap, p: Prefs) {
        val small = withContext(Dispatchers.Default) {
            val argb = IntArray(W * H)
            Bitmap.createScaledBitmap(frame, W, H, true).getPixels(argb, 0, W, 0, 0, W, H)
            argb
        }
        val faceImage = withContext(Dispatchers.Default) { Bitmap.createScaledBitmap(frame, 360, 640, true) }
        val quarter = s.quarter
        val face = findFace(faceImage, quarter)
        val r = result
        val iso = ((r?.get(CaptureResult.SENSOR_SENSITIVITY) ?: 0) * (r?.get(CaptureResult.CONTROL_POST_RAW_SENSITIVITY_BOOST) ?: 100) / 100)
        val ns = r?.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: 0L
        val fNumber = r?.get(CaptureResult.LENS_APERTURE) ?: 1.8f
        val gains = r?.get(CaptureResult.COLOR_CORRECTION_GAINS)
        val kelvin = gains?.let { MoodReader.kelvin(it.red, it.blue) }
        val ev = if (iso > 0 && ns > 0) SceneAnalyzer.sceneEv(fNumber, ns, iso) else null
        val shown = withContext(Dispatchers.Default) { analyzer.luma(small) }
        val luma = Turn.pixels(shown, W, H, quarter)
        val (w, h) = if (quarter % 2 == 0) W to H else H to W
        val stats = analyzer.analyze(luma)
        val faceLuma = face?.let { analyzer.faceLuma(luma, w, h, it) }
        val hot = power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
        // Live lighting changes the picture, so readings of the real light would be wrong.
        val honest = s.light == null && s.effect == null && !s.adjust.changesTone
        val overlay = withContext(Dispatchers.Default) {
            Overlay.render(shown, W, H, p.zebra, p.peaking, p.falseColor)?.let { Bitmap.createBitmap(it, W, H, Bitmap.Config.ARGB_8888) }
        }
        val front = s.lens?.front == true
        _state.update {
            it.copy(live = Live(
                iso, ns, kelvin, r?.get(CaptureResult.LENS_FOCUS_DISTANCE) ?: 0f, if (p.scope == Scope.HISTOGRAM) stats.histogram else null,
                if (p.scope == Scope.WAVEFORM) Bitmap.createBitmap(Overlay.waveform(luma, w, h), w, 64, Bitmap.Config.ARGB_8888) else null, face, overlay,
                it.live.roll, listOfNotNull(ShotGuide.size(face), ShotGuide.angle(if (front) -pitch else pitch, it.live.roll)).joinToString(" · "),
                if (p.coach && honest && face != null) LightCoach.read(luma, w, h, face, analyzer) else null, hot,
                it.shot?.let { shot -> ShotCoach.advise(shot, if (front) -pitch else pitch, it.live.roll, face, motion, it.recording) },
            ))
        }
        pushLight()
        if (!p.auto) return

        keepLampsSteady(ev, ns, iso, stats, faceLuma, honest)
        followFace(face)
        if (steady.setting == null && honest && s.manual.iso == null && s.manual.ev == 0 && !s.focusLocked) {
            val next = ExposureAssist.next(evIndex, s.limits.evRange, s.limits.evStep, stats, faceLuma)
            if (next != evIndex) { evIndex = next; applyEv() }
        }
        if (steady.setting == null) holdFilmShutter(iso, ns)
        if (recording != null || countdownJob?.isActive == true) return // nothing may jump during a take

        val l = s.limits
        val boost = camera?.cameraInfo?.isLowLightBoostSupported == true && !usesEffect && steady.setting == null
        val d = director.update(SceneInput(ev, stats, faceLuma, hot, p.hdr), Capabilities(l.resolutions, 60 in l.fps, l.hdr, l.stabilization, boost))
        val moodBefore = s.look
        if (honest) _state.update { it.copy(mood = moodReader.update(MoodInput(ev, kelvin, stats, MoodReader.colorfulness(small), face != null))) }
        _state.update { it.copy(autoReason = d.reason) }
        val plan = planFrom(d.plan)
        if (plan != wanted || needsEffect() != usesEffect) bind(plan) else if (s.look != moodBefore) { pushLight(); applyControls() }
        if (!s.torch) setBoost(boost && d.lowLightBoost)
    }

    private fun setBoost(on: Boolean) {
        if (on == boosted) return
        boosted = on
        runCatching { camera?.cameraControl?.enableLowLightBoostAsync(on) }
    }

    /** Takes over exposure under lamps when the phone's own choice of shutter would flicker. */
    private fun keepLampsSteady(ev: Float?, ns: Long, iso: Int, stats: FrameStats, faceLuma: Float?, honest: Boolean) {
        val range = s.limits.iso ?: return
        if (s.manual.iso != null || s.limits.shutterNs?.contains(Lamps.pulseNs(mainsHz)) != true) return
        val before = steady.setting
        if (before == null) {
            steady.consider(ev, ns, iso, stats.meanLuma, range, s.plan.fps, mainsHz, s.prefs.lampFix != LampFix.AUTO)
            if (steady.setting != null) { filmHeld = false; setBoost(false) }
        } else if (!s.focusLocked) {
            val style = if (honest) null else Triple(s.light to s.lightStrength, s.effect, s.adjust)
            steady.update(stats.meanLuma, faceLuma, stats.clipped, style, s.manual.ev * s.limits.evStep, if (recording != null) .1f else .3f, range, s.plan.fps, mainsHz)
        }
        if (steady.setting != before) { applyControls(); if (steady.setting == null) applyEv() }
    }

    /** Keeps motion looking natural by fixing the shutter while ISO follows the light. */
    private fun holdFilmShutter(iso: Int, ns: Long) {
        val isoMin = s.limits.iso?.first ?: return
        if (!s.prefs.filmMotion || !s.limits.shutterPriority || iso == 0 || ns == 0L) return
        val hold = s.manual.iso == null && !boosted &&
            Film.hold(filmHeld, Film.isoFor(iso, ns, Film.shutterNs(s.plan.fps, mainsHz)), isoMin)
        // Starting mid-clip would visibly change the motion. Stopping has to stay possible, or bright scenes blow out.
        if (hold == filmHeld || (hold && recording != null)) return
        filmHeld = hold
        applyControls()
    }

    /** Meters exposure on the face. Focus stays continuous, so a moving speaker doesn't go soft. */
    private fun followFace(face: FaceBox?) {
        if (System.currentTimeMillis() < focusHeldUntil || s.manual.iso != null || steady.setting != null) return
        val cam = camera ?: return
        faceMisses = if (face == null) faceMisses + 1 else 0
        if (face == null) {
            // Detection skips a frame now and then. Reacting to that would make the brightness pump.
            if (meteredFace != null && faceMisses > 15) { meteredFace = null; cam.cameraControl.cancelFocusAndMetering() }
        } else if (ExposureAssist.moved(meteredFace, face)) {
            meteredFace = face
            val (x, y) = Turn.screen(face.cx, face.cy, s.quarter)
            val pt = preview.meteringPointFactory.createPoint(x * preview.width, y * preview.height, .2f)
            cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(pt, FocusMeteringAction.FLAG_AE).disableAutoCancel().build())
        }
    }

    private suspend fun findFace(b: Bitmap, quarter: Int): FaceBox? = suspendCancellableCoroutine { c ->
        faces.process(InputImage.fromBitmap(b, Turn.degrees(quarter))).addOnCompleteListener { t ->
            val f = if (t.isSuccessful) t.result.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }?.boundingBox else null
            val (w, h) = if (quarter % 2 == 0) 360f to 640f else 640f to 360f
            c.resume(f?.let { r ->
                fun n(v: Int, of: Float) = (v / of).coerceIn(0f, 1f)
                FaceBox(n(r.left, w), n(r.top, h), n(r.right, w), n(r.bottom, h))
            })
        }
    }

    override fun onSensorChanged(e: SensorEvent) {
        val (x, y, z) = e.values
        if (e.sensor.type == Sensor.TYPE_GYROSCOPE) {
            // Turning around the vertical is a pan; whatever is left, apart from roll, is a tilt.
            val (gx, gy, gz) = gravity
            val pan = Math.toDegrees(((x * gx + y * gy + z * gz) / 9.81f).toDouble()).toFloat()
            val flat = hypot(gx, gy).coerceAtLeast(.5f)
            val tilt = Math.toDegrees(((x * gy - y * gx) / flat).toDouble()).toFloat()
            motion = Motion(motion.pan * .9f + pan * .1f, motion.tilt * .9f + tilt * .1f)
            return
        }
        gravity[0] = x; gravity[1] = y; gravity[2] = z
        pitch = -Math.toDegrees(asin((z / 9.81f).coerceIn(-1f, 1f).toDouble())).toFloat()
        val roll = Math.toDegrees(atan2(x, y).toDouble()).toFloat()
        val level = if (abs(z) > 8.5f) 0f else roll - (roll / 90).roundToInt() * 90 // lying flat, tilt has no meaning
        renderer.state = renderer.state.copy(rollDegrees = level)
        if (abs(level - s.live.roll) > .4f) _state.update { it.copy(live = it.live.copy(roll = level)) }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    // ---- Recording ----

    override fun record() {
        if (recording != null) { recording?.stop(); return }
        if (countdownJob?.isActive == true) { countdownJob?.cancel(); _state.update { it.copy(countdown = 0) }; return }
        countDown(s.prefs.countdown)
    }

    private fun countDown(n: Int) {
        countdownJob?.cancel()
        if (n == 0) { startRecording(); return }
        countdownJob = owner.lifecycleScope.launch {
            for (i in n downTo 1) { _state.update { it.copy(countdown = i) }; delay(1000) }
            _state.update { it.copy(countdown = 0) }
            startRecording()
        }
    }

    private fun startRecording() {
        val v = video ?: return
        updateStorage()
        if (s.minutesLeft < 1) { say("Storage is almost full. Delete something, then record."); return }
        val name = "Sameer_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val out = MediaStoreOutputOptions.Builder(activity.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Sameer Camera")
            }).build()
        val pending = v.output.prepareRecording(activity, out)
        val mic = ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (mic) pending.withAudioEnabled() else say("Recording without sound. Allow the microphone in Settings to record sound.")
        if (s.prefs.lockWbOnRecord) { wbLocked = true; applyControls() }
        _state.update { it.copy(recording = true, paused = false, seconds = 0) }
        recording = pending.start(main, ::onRecordEvent)
    }

    private fun onRecordEvent(e: VideoRecordEvent) {
        when (e) {
            is VideoRecordEvent.Status -> _state.update {
                it.copy(
                    seconds = e.recordingStats.recordedDurationNanos / 1_000_000_000,
                    audioLevel = e.recordingStats.audioStats.audioAmplitude.toFloat().coerceIn(0f, 1f),
                )
            }
            is VideoRecordEvent.Pause -> _state.update { it.copy(paused = true) }
            is VideoRecordEvent.Resume -> _state.update { it.copy(paused = false) }
            is VideoRecordEvent.Finalize -> finished(e)
            else -> Unit
        }
    }

    private fun finished(e: VideoRecordEvent.Finalize) {
        recording = null; wbLocked = false
        _state.update { it.copy(recording = false, paused = false, audioLevel = 0f) }
        val uri = e.outputResults.outputUri
        val saved = e.recordingStats.numBytesRecorded > 0 && e.error != VideoRecordEvent.Finalize.ERROR_NO_VALID_DATA
        if (saved) _state.update { it.copy(lastClip = uri) }
        if (e.hasError()) Log.e(TAG, "Recording ended with error ${e.error}", e.cause)
        when {
            !saved -> say("Nothing was saved. Record for at least a second.")
            e.error == VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE -> say("Storage filled up. The clip up to that point is saved.")
            e.hasError() -> say("Recording stopped early. The clip up to that point is saved.")
            else -> owner.lifecycleScope.launch {
                val facts = withContext(Dispatchers.IO) { checkClip(activity, uri) }
                lastFacts = facts
                say(listOfNotNull(if (facts == null) "Saved to Movies/Sameer Camera." else "Saved: $facts.", nextShot()).joinToString(" "))
            }
        }
        refresh(); updateStorage()
    }

    override fun pause() { if (s.paused) recording?.resume() else recording?.pause() }

    private fun updateStorage() {
        val free = runCatching { Environment.getExternalStorageDirectory().usableSpace }.getOrDefault(0L)
        val perMinute = s.plan.bitrate(s.prefs.bitrate) / 8L * 60
        _state.update { it.copy(minutesLeft = (free - 300_000_000L).coerceAtLeast(0) / perMinute) }
    }

    override fun openLastClip() {
        val uri = s.lastClip ?: return
        runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
            .onFailure { say("The clip is in Movies/Sameer Camera in your gallery.") }
    }

    override fun shareReport() {
        val p = s.plan; val l = s.live
        val now = listOf(
            "Lens ${s.lens?.label} (camera ${s.lens?.id}) · zoom ${s.zoom}",
            "${p.res.label} ${p.fps} fps · HDR ${p.hdr} · steady ${p.stabilize} · ${p.bitrate(s.prefs.bitrate) / 1_000_000} Mbps asked",
            "ISO ${l.iso} · shutter 1/${if (l.shutterNs > 0) 1_000_000_000 / l.shutterNs else 0} s · lamp control ${steady.setting != null}",
            "Look ${s.look.label} · light ${s.light?.label} · effect ${s.effect?.label} · drawn on video $usesEffect · crisp ${s.prefs.crisp}",
            "Last clip ${lastFacts ?: "none"}",
        ).joinToString("\n", "Now\n", "\n\n")
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, now + phoneReport(activity))
        activity.startActivity(Intent.createChooser(send, "Share phone report"))
    }

    override fun dismissMessage() = _state.update { it.copy(message = null) }

    private fun say(text: String) = _state.update { it.copy(message = text) }

    private companion object {
        const val TAG = "CameraEngine"
        const val W = 108
        const val H = 192
    }
}
