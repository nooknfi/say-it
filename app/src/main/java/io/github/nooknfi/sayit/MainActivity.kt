package io.github.nooknfi.sayit

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nooknfi.sayit.ui.SayItApp
import io.github.nooknfi.sayit.ui.SayItTheme

class MainActivity : ComponentActivity() {
    internal val vm: AppViewModel by viewModels()
    private var wanted = Mode.OFF
    private var visitedVoiceSettings = false

    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.startListening(wanted) else vm.show("Say it can only translate speech if you allow the microphone.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            LaunchedEffect(state.mode != Mode.OFF) {
                if (state.mode != Mode.OFF) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            SayItTheme { SayItApp(state, vm, ::listen, ::installVoices) }
        }
    }

    private fun listen(mode: Mode) {
        wanted = mode
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            vm.startListening(mode)
        } else {
            askMic.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun installVoices() {
        visitedVoiceSettings = true
        try {
            startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
        } catch (e: ActivityNotFoundException) {
            try {
                startActivity(Intent("com.android.settings.TTS_SETTINGS"))
            } catch (e: ActivityNotFoundException) {
                vm.show("Look for Text-to-speech in your phone's Settings.")
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (visitedVoiceSettings) {
            visitedVoiceSettings = false
            vm.reloadVoices()
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) vm.stopListening()
    }
}
