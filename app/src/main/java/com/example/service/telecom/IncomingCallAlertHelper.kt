package com.example.service.telecom

import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.speech.tts.TextToSpeech
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class IncomingCallAlertHelper @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var flashJob: Job? = null
    private var ttsJob: Job? = null
    private var tts: TextToSpeech? = null
    @Volatile
    private var ttsReady: Boolean = false
    private var backCameraId: String? = null
    private var flipSensorListener: SensorEventListener? = null

    init {
        initBackCameraId()
    }

    private fun initBackCameraId() {
        runCatching {
            val camMgr = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
            backCameraId = camMgr.cameraIdList.firstOrNull { id ->
                val chars = camMgr.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val lensFacing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && lensFacing == CameraCharacteristics.LENS_FACING_BACK
            } ?: camMgr.cameraIdList.firstOrNull { id ->
                camMgr.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }
    }

    private fun ensureTtsInitialized(onReady: () -> Unit) {
        if (tts != null && ttsReady) {
            onReady()
            return
        }
        runCatching {
            tts?.shutdown()
            tts = TextToSpeech(context) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = true
                    runCatching {
                        val res = tts?.setLanguage(Locale.getDefault())
                        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                            tts?.setLanguage(Locale.US)
                        }
                        tts?.setSpeechRate(0.95f)
                    }
                    onReady()
                }
            }
        }
    }

    fun startIncomingAlerts(
        displayName: String?,
        number: String,
        announceName: Boolean,
        flashOnCall: Boolean,
        flipToSilence: Boolean = false,
        onFlipSilence: (() -> Unit)? = null
    ) {
        stopAllAlerts()
        if (flashOnCall) {
            startFlashBlink()
        }
        if (announceName) {
            val spokenTarget = displayName
                ?.takeIf { it.isNotBlank() && !it.startsWith("Unknown", ignoreCase = true) }
                ?: number.replace("+", "plus ").toCharArray().joinToString(" ")
            startAnnouncerLoop("Incoming call from $spokenTarget")
        }
        if (flipToSilence && onFlipSilence != null) {
            startFlipToSilenceMonitor(onFlipSilence)
        }
    }

    private fun startFlipToSilenceMonitor(onFlipSilence: () -> Unit) {
        runCatching {
            val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
            val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
            var sawFaceUp = false
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val z = event.values.getOrNull(2) ?: return
                    if (z > 6.5f) {
                        sawFaceUp = true
                    } else if (sawFaceUp && z < -7.5f) {
                        stopFlipMonitorOnly()
                        onFlipSilence()
                    }
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            flipSensorListener = listener
            sm.registerListener(listener, accel, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    private fun stopFlipMonitorOnly() {
        val listener = flipSensorListener ?: return
        flipSensorListener = null
        runCatching {
            (context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager)?.unregisterListener(listener)
        }
    }

    private fun startAnnouncerLoop(phrase: String) {
        ttsJob?.cancel()
        ttsJob = scope.launch {
            delay(450L)
            ensureTtsInitialized {
                scope.launch {
                    repeat(5) { idx ->
                        if (ttsJob?.isActive != true) return@launch
                        runCatching {
                            tts?.speak(
                                phrase,
                                TextToSpeech.QUEUE_FLUSH,
                                null,
                                "nihad_announcer_$idx"
                            )
                        }
                        delay(3800L)
                    }
                }
            }
        }
    }

    private fun startFlashBlink() {
        flashJob?.cancel()
        val camMgr = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        if (backCameraId == null) initBackCameraId()
        val camId = backCameraId ?: return
        flashJob = scope.launch(Dispatchers.IO) {
            try {
                var on = false
                while (isActive) {
                    on = !on
                    runCatching { camMgr.setTorchMode(camId, on) }
                    delay(if (on) 240L else 280L)
                }
            } finally {
                runCatching { camMgr.setTorchMode(camId, false) }
            }
        }
    }

    fun stopAllAlerts() {
        stopFlipMonitorOnly()
        flashJob?.cancel()
        flashJob = null
        ttsJob?.cancel()
        ttsJob = null
        runCatching { tts?.stop() }
        runCatching {
            val camMgr = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            val camId = backCameraId
            if (camMgr != null && camId != null) {
                camMgr.setTorchMode(camId, false)
            }
        }.onFailure {
            Log.d(TAG, "Torch reset skipped: ${it.message}")
        }
    }

    companion object {
        private const val TAG = "IncomingCallAlertHelper"

        fun openWhatsAppDirect(context: Context, rawNumber: String, initialMessage: String? = null) {
            val digits = rawNumber.replace(Regex("[^0-9]"), "")
            if (digits.isBlank()) return
            val intlDigits = when {
                digits.startsWith("01") && digits.length == 11 -> "88$digits"
                digits.startsWith("880") -> digits
                else -> digits
            }
            val url = buildString {
                append("https://wa.me/")
                append(intlDigits)
                if (!initialMessage.isNullOrBlank()) {
                    append("?text=")
                    append(Uri.encode(initialMessage))
                }
            }
            runCatching {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        }
    }
}
