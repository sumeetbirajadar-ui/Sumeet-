package app.sameer.camera

import android.Manifest.permission.CAMERA
import android.Manifest.permission.RECORD_AUDIO
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.runtime.collectAsState
import app.sameer.camera.camera.CameraEngine
import app.sameer.camera.ui.CameraScreen
import app.sameer.camera.ui.PermissionScreen

class MainActivity : ComponentActivity() {
    private var engine by mutableStateOf<CameraEngine?>(null)
    private var refused by mutableStateOf(false)
    private val ask = registerForActivityResult(RequestMultiplePermissions()) { openIfAllowed(); refused = engine == null }

    private val voice = registerForActivityResult(StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { engine?.ask(it) }
    }

    /** Uses the phone's own speech typing, so this app never handles the audio. */
    private fun listen() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "What do you want to film?")
        try { voice.launch(i) } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Speech typing isn't installed. Type your request instead.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val e = engine
            if (e == null) PermissionScreen(refused) {
                if (refused && !shouldShowRequestPermissionRationale(CAMERA)) {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                } else ask.launch(arrayOf(CAMERA, RECORD_AUDIO))
            } else {
                val state by e.state.collectAsState()
                CameraScreen(state, e, onVoice = ::listen) { AndroidView({ _ -> e.preview }, it) }
            }
        }
    }

    override fun onResume() { super.onResume(); openIfAllowed() }

    private fun openIfAllowed() {
        if (engine == null && checkSelfPermission(CAMERA) == PackageManager.PERMISSION_GRANTED) {
            engine = CameraEngine(this, this).also { it.start() }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val e = engine
        if (e != null && e.state.value.prefs.volumeKey && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            if (event.repeatCount == 0) e.record()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() { engine?.close(); super.onDestroy() }
}
