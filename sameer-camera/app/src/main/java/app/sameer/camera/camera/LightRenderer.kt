package app.sameer.camera.camera

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import androidx.camera.core.CameraEffect
import androidx.camera.core.ProcessingException
import androidx.camera.core.SurfaceOutput
import androidx.camera.core.SurfaceProcessor
import androidx.camera.core.SurfaceRequest
import androidx.core.util.Consumer
import app.sameer.camera.auto.Adjust
import app.sameer.camera.auto.Effect
import app.sameer.camera.auto.FaceBox
import app.sameer.camera.auto.LightStyle
import app.sameer.camera.auto.Look
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executor
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

data class LightState(
    val style: LightStyle? = null,
    val strength: Float = 1f,
    /** Set only when the phone's image processor can't apply the look itself. */
    val look: Look = Look.NATURAL,
    val face: FaceBox? = null,
    val horizonLock: Boolean = false,
    val rollDegrees: Float = 0f,
    val frontCamera: Boolean = false,
    /** How the phone is held. The recording is upright, but the preview is always portrait. */
    val quarter: Int = 0,
    val effect: Effect? = null,
    val adjust: Adjust = Adjust(),
)

class LightEffect(val renderer: LightRenderer, onError: (Throwable) -> Unit) :
    CameraEffect(PREVIEW or VIDEO_CAPTURE, renderer.executor, renderer, Consumer { onError(it) })

/** Draws every camera frame through light.frag into both the preview and the recording. */
class LightRenderer(private val context: Context) : SurfaceProcessor, SurfaceTexture.OnFrameAvailableListener {
    @Volatile var state = LightState()

    private val thread = HandlerThread("light").apply { start() }
    private val handler = Handler(thread.looper)
    val executor = Executor { r -> if (!handler.post(r)) Log.w(TAG, "Renderer already closed") }

    private var display = EGL14.EGL_NO_DISPLAY
    private var eglContext = EGL14.EGL_NO_CONTEXT
    private var config: EGLConfig? = null
    private var pbuffer: EGLSurface = EGL14.EGL_NO_SURFACE
    private var program = 0
    private var texture = 0
    private val uniforms = HashMap<String, Int>()
    private val outputs = LinkedHashMap<SurfaceOutput, EGLSurface>()
    private var input: SurfaceTexture? = null
    private val raw = FloatArray(16)
    private val full = FloatArray(16)
    private val face = floatArrayOf(.5f, .38f, .26f)
    private var roll = 0f
    private val quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer()
        .apply { put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)); position(0) }

    override fun onInputSurface(request: SurfaceRequest) {
        try {
            ensureGl()
            val tex = newTexture() // one per input, because a new input can arrive before the old one is released
            val st = SurfaceTexture(tex)
            st.setDefaultBufferSize(request.resolution.width, request.resolution.height)
            val surface = Surface(st)
            input = st; texture = tex
            request.provideSurface(surface, executor) {
                st.setOnFrameAvailableListener(null)
                if (input === st) input = null
                st.release(); surface.release()
                makeCurrent(pbuffer); GLES30.glDeleteTextures(1, intArrayOf(tex), 0)
            }
            st.setOnFrameAvailableListener(this, handler)
        } catch (e: RuntimeException) {
            Log.e(TAG, "Light input failed", e); throw ProcessingException()
        }
    }

    override fun onOutputSurface(output: SurfaceOutput) {
        try {
            ensureGl()
            val surface = output.getSurface(executor) {
                outputs.remove(output)?.let { makeCurrent(pbuffer); EGL14.eglDestroySurface(display, it) }
                output.close()
            }
            val egl = EGL14.eglCreateWindowSurface(display, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
            check(egl != EGL14.EGL_NO_SURFACE) { "eglCreateWindowSurface ${EGL14.eglGetError()}" }
            outputs[output] = egl
        } catch (e: RuntimeException) {
            Log.e(TAG, "Light output failed", e); throw ProcessingException()
        }
    }

    override fun onFrameAvailable(st: SurfaceTexture) {
        if (st !== input) return
        makeCurrent(pbuffer)
        st.updateTexImage()
        st.getTransformMatrix(raw)
        val s = state
        follow(s)
        for ((out, egl) in outputs.entries.toList()) {
            out.updateTransformMatrix(full, raw)
            if (!makeCurrent(egl)) continue
            draw(s, out.size.width, out.size.height, if (out.targets and CameraEffect.PREVIEW != 0) s.quarter else 0)
            EGLExt.eglPresentationTimeANDROID(display, egl, st.timestamp)
            EGL14.eglSwapBuffers(display, egl)
        }
    }

    /** Face readings arrive a few times a second; gliding towards them keeps the light from jumping. */
    private fun follow(s: LightState) {
        s.face?.let {
            face[0] += (it.cx - face[0]) * .08f
            face[1] += (it.cy - face[1]) * .08f
            face[2] += ((it.bottom - it.top).coerceIn(.08f, .6f) - face[2]) * .08f
        }
        // Give up on big tilts: those are on purpose.
        val target = if (s.horizonLock && abs(s.rollDegrees) < MAX_ROLL * 2) s.rollDegrees.coerceIn(-MAX_ROLL, MAX_ROLL) else 0f
        roll += (target - roll) * .35f
    }

    private fun draw(s: LightState, w: Int, h: Int, quarter: Int) {
        GLES30.glViewport(0, 0, w, h)
        GLES30.glUseProgram(program)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture)
        // Camera buffers are stored top row first, so an unmirrored picture flips once (negative
        // determinant). The front preview is always mirrored; a recording may not be.
        val mirrored = full[0] * full[5] - full[1] * full[4] > 0
        val flip = s.frontCamera && !mirrored
        val aspect = w.toFloat() / h
        val tilt = Math.toRadians(if (flip) -roll.toDouble() else roll.toDouble())
        val zoom = if (s.horizonLock) {
            val m = Math.toRadians(MAX_ROLL.toDouble())
            (cos(m) + maxOf(aspect, 1 / aspect) * sin(m)).toFloat()
        } else 1f
        GLES30.glUniformMatrix4fv(u("uTexMatrix"), 1, false, full, 0)
        GLES30.glUniform3f(u("uHorizon"), cos(tilt).toFloat(), sin(tilt).toFloat(), zoom)
        GLES30.glUniform1f(u("uAspect"), aspect)
        GLES30.glUniform1f(u("uFlip"), if (flip) 1f else 0f)
        val a = s.adjust
        GLES30.glUniform1f(u("uEffect"), s.effect?.let { it.ordinal + 1f } ?: 0f)
        GLES30.glUniform4f(u("uTone"), a.exposure, a.contrast, a.highlights, a.shadows)
        GLES30.glUniform4f(u("uColor"), a.warmth, a.tint, a.vibrance, a.saturation)
        GLES30.glUniform4f(u("uFinish"), a.clarity, a.dehaze, a.vignette, a.grain)
        GLES30.glUniform1f(u("uSkin"), a.skin)
        GLES30.glUniform1f(u("uTurn"), quarter.toFloat())
        GLES30.glUniform3fv(u("uFace"), 1, face, 0)
        val l = s.style ?: LightStyle.HIGH_KEY
        GLES30.glUniform1f(u("uStrength"), if (s.style == null) 0f else s.strength)
        GLES30.glUniform3fv(u("uAmbient"), 1, l.ambient.toArray(), 0)
        GLES30.glUniform3fv(u("uKey"), 1, l.key.toArray(), 0)
        GLES30.glUniform3fv(u("uLeft"), 1, l.left.toArray(), 0)
        GLES30.glUniform3fv(u("uRight"), 1, l.right.toArray(), 0)
        GLES30.glUniform3f(u("uPool"), l.radius, l.dx, l.dy)
        GLES30.glUniform1f(u("uGobo"), l.gobo.ordinal.toFloat())
        GLES30.glUniform1f(u("uSaturation"), l.saturation)
        GLES30.glUniform1f(u("uFlicker"), l.flicker)
        GLES30.glUniform1f(u("uTime"), (System.nanoTime() / 1_000_000 % 600_000) / 1000f)
        GLES30.glUniform3fv(u("uLookShadow"), 1, s.look.shadow.toArray(), 0)
        GLES30.glUniform3fv(u("uLookHigh"), 1, s.look.high.toArray(), 0)
        GLES30.glUniform4f(u("uLookTone"), s.look.contrast, s.look.lift, s.look.gain, s.look.gamma)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, quad)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun u(name: String) = uniforms.getOrPut(name) { GLES30.glGetUniformLocation(program, name) }

    private fun makeCurrent(s: EGLSurface) = EGL14.eglMakeCurrent(display, s, s, eglContext)

    private fun ensureGl() {
        if (program != 0) { makeCurrent(pbuffer); return }
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize" }
        val attrs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGLExt.EGL_RECORDABLE_ANDROID, 1, EGL14.EGL_NONE,
        )
        val found = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
        check(EGL14.eglChooseConfig(display, attrs, 0, found, 0, 1, n, 0) && n[0] > 0) { "eglChooseConfig" }
        config = found[0]
        eglContext = EGL14.eglCreateContext(
            display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0,
        )
        check(eglContext != EGL14.EGL_NO_CONTEXT) { "eglCreateContext" }
        pbuffer = EGL14.eglCreatePbufferSurface(
            display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0,
        )
        makeCurrent(pbuffer)
        Matrix.setIdentityM(full, 0)
        program = link(asset("light.vert"), externalSampler(asset("light.frag")))
    }

    private fun newTexture(): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, ids[0])
        for ((k, v) in listOf(
            GLES30.GL_TEXTURE_MIN_FILTER to GLES30.GL_LINEAR, GLES30.GL_TEXTURE_MAG_FILTER to GLES30.GL_LINEAR,
            GLES30.GL_TEXTURE_WRAP_S to GLES30.GL_CLAMP_TO_EDGE, GLES30.GL_TEXTURE_WRAP_T to GLES30.GL_CLAMP_TO_EDGE,
        )) GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, k, v)
        return ids[0]
    }

    private fun asset(name: String) = context.assets.open("shaders/$name").bufferedReader().use { it.readText() }

    private fun link(vs: String, fs: String): Int {
        val p = GLES30.glCreateProgram()
        for ((type, src) in listOf(GLES30.GL_VERTEX_SHADER to vs, GLES30.GL_FRAGMENT_SHADER to fs)) {
            val s = GLES30.glCreateShader(type)
            GLES30.glShaderSource(s, src); GLES30.glCompileShader(s)
            val ok = IntArray(1); GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { "Shader: ${GLES30.glGetShaderInfoLog(s)}" }
            GLES30.glAttachShader(p, s)
        }
        GLES30.glBindAttribLocation(p, 0, "aFramePosition")
        GLES30.glLinkProgram(p)
        val ok = IntArray(1); GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "Link: ${GLES30.glGetProgramInfoLog(p)}" }
        return p
    }

    fun release() {
        handler.post {
            input?.setOnFrameAvailableListener(null)
            if (display != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                outputs.forEach { (o, e) -> EGL14.eglDestroySurface(display, e); o.close() }
                outputs.clear()
                EGL14.eglDestroySurface(display, pbuffer)
                EGL14.eglDestroyContext(display, eglContext)
                display = EGL14.EGL_NO_DISPLAY; program = 0
            }
            thread.quitSafely()
        }
    }

    companion object {
        private const val TAG = "LightRenderer"
        /** Largest tilt that horizon lock corrects. More would need a tighter crop and lose detail. */
        const val MAX_ROLL = 10f

        /** Camera frames use a special texture type. The shader file keeps the plain one so it can be tested off-device. */
        fun externalSampler(src: String) = src
            .replace("#version 300 es", "#version 300 es\n#extension GL_OES_EGL_image_external_essl3 : require")
            .replace("uniform sampler2D", "uniform samplerExternalOES")
    }
}
