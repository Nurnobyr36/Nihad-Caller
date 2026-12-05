package com.example.service.recorder

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.local.dao.VaultRecordingDao
import com.example.data.local.entity.VaultRecordingEntity
import com.example.data.local.security.SecureStorageManager
import com.example.domain.model.CallTransport
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * SmartCallRecorder handles:
 * 1) Direct two-way PCM capture for SIP/VoIP calls -> WAV -> AES-256-GCM Encrypted Vault.
 * 2) SIM call recording via MediaRecorder with multi-source fallback & AudioRecord fallback.
 * 3) Standalone Voice Memo / Mic Recorder directly into the Encrypted Vault.
 */
@Singleton
class SmartCallRecorder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val secureStorage: SecureStorageManager,
    private val vaultDao: VaultRecordingDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _isVoiceMemoActive = MutableStateFlow(false)
    val isVoiceMemoActive: StateFlow<Boolean> = _isVoiceMemoActive.asStateFlow()

    private val _liveAmplitude = MutableStateFlow(0f)
    val liveAmplitude: StateFlow<Float> = _liveAmplitude.asStateFlow()

    private val _recordingStatusNote = MutableStateFlow<String?>(null)
    val recordingStatusNote: StateFlow<String?> = _recordingStatusNote.asStateFlow()

    private var activeCallId: String? = null
    private var activePhoneNumber: String = ""
    private var activeContactName: String? = null
    private var activeTransport: CallTransport = CallTransport.SIM_1
    private var activeRouteLabel: String = ""
    private var startMillis: Long = 0L

    private var simMediaRecorder: MediaRecorder? = null
    private var tempPlainFile: File? = null
    private var sipPcmBuffer: ByteArrayOutputStream? = null
    private var directPcmJob: Job? = null
    private var directPcmSampleRate: Int = 8000
    private val waveformSamples = mutableListOf<Float>()

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    @Synchronized
    fun startRecording(
        callId: String,
        phoneNumber: String,
        contactName: String?,
        transport: CallTransport,
        routeLabel: String
    ): Boolean {
        if (_isRecording.value) return false
        if (!hasMicPermission()) {
            _recordingStatusNote.value = "Microphone permission required to record"
            return false
        }

        activeCallId = callId
        activePhoneNumber = phoneNumber
        activeContactName = contactName
        activeTransport = transport
        activeRouteLabel = routeLabel
        startMillis = System.currentTimeMillis()
        directPcmSampleRate = 8000
        synchronized(waveformSamples) { waveformSamples.clear() }

        return if (transport == CallTransport.SIP) {
            sipPcmBuffer = ByteArrayOutputStream()
            _isRecording.value = true
            _recordingStatusNote.value = "VoIP two-way recording active"
            true
        } else {
            startSimMediaRecorder()
        }
    }

    @Synchronized
    fun startVoiceMemoRecording(label: String = "Voice Memo"): Boolean {
        if (_isRecording.value) return false
        if (!hasMicPermission()) {
            _recordingStatusNote.value = "Microphone permission required for voice recording"
            return false
        }

        activeCallId = "memo_${UUID.randomUUID()}"
        activePhoneNumber = label
        activeContactName = "Voice Note"
        activeTransport = CallTransport.SIM_1
        activeRouteLabel = "Mic Vault"
        startMillis = System.currentTimeMillis()
        directPcmSampleRate = 16000
        synchronized(waveformSamples) { waveformSamples.clear() }
        sipPcmBuffer = ByteArrayOutputStream()
        _isRecording.value = true
        _isVoiceMemoActive.value = true
        _recordingStatusNote.value = "Recording encrypted voice memo..."

        startDirectAudioRecordCapture(
            sampleRate = 16000,
            source = MediaRecorder.AudioSource.MIC
        )
        return true
    }

    @SuppressLint("MissingPermission")
    private fun startDirectAudioRecordCapture(sampleRate: Int, source: Int) {
        directPcmJob?.cancel()
        directPcmJob = scope.launch {
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            val audioRecord = runCatching {
                AudioRecord(
                    source,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
            }.getOrNull()?.takeIf { it.state == AudioRecord.STATE_INITIALIZED }
                ?: runCatching {
                    AudioRecord(
                        MediaRecorder.AudioSource.DEFAULT,
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        minBuf
                    )
                }.getOrNull()?.takeIf { it.state == AudioRecord.STATE_INITIALIZED }

            if (audioRecord == null) {
                _recordingStatusNote.value = "Microphone hardware busy or unavailable"
                _isRecording.value = false
                _isVoiceMemoActive.value = false
                return@launch
            }

            val shortBuf = ShortArray(640)
            try {
                audioRecord.startRecording()
                while (isActive && _isRecording.value) {
                    val read = audioRecord.read(shortBuf, 0, shortBuf.size)
                    if (read > 0) {
                        val slice = if (read == shortBuf.size) shortBuf else shortBuf.copyOf(read)
                        appendRawPcmFrame(slice)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Direct AudioRecord loop ended: ${e.message}")
            } finally {
                _liveAmplitude.value = 0f
                runCatching {
                    audioRecord.stop()
                    audioRecord.release()
                }
            }
        }
    }

    private fun startSimMediaRecorder(): Boolean {
        val sourcesToTry = listOf(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.DEFAULT
        )

        for (source in sourcesToTry) {
            val outFile = File(context.cacheDir, "rec_tmp_${UUID.randomUUID()}.m4a")
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            try {
                recorder.setAudioSource(source)
                recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                recorder.setAudioSamplingRate(44100)
                recorder.setAudioEncodingBitRate(96000)
                recorder.setOutputFile(outFile.absolutePath)
                recorder.prepare()
                recorder.start()
                simMediaRecorder = recorder
                tempPlainFile = outFile
                _isRecording.value = true
                _recordingStatusNote.value = when (source) {
                    MediaRecorder.AudioSource.MIC, MediaRecorder.AudioSource.DEFAULT ->
                        "Recording via Microphone (turn on Speaker for remote voice)"
                    else -> "Call recording active"
                }
                return true
            } catch (e: Exception) {
                Log.w(TAG, "AudioSource $source failed: ${e.message}")
                runCatching { recorder.release() }
                runCatching { outFile.delete() }
            }
        }

        // Last resort fallback: raw PCM capture via AudioRecord
        sipPcmBuffer = ByteArrayOutputStream()
        directPcmSampleRate = 16000
        _isRecording.value = true
        _recordingStatusNote.value = "Recording via Mic PCM fallback"
        startDirectAudioRecordCapture(16000, MediaRecorder.AudioSource.MIC)
        return true
    }

    fun appendSipPcmFrame(callId: String, pcmSamples: ShortArray) {
        if (!_isRecording.value || activeCallId != callId) return
        appendRawPcmFrame(pcmSamples)
    }

    private fun appendRawPcmFrame(pcmSamples: ShortArray) {
        val buf = sipPcmBuffer ?: return
        var maxAmp = 0
        val bb = ByteBuffer.allocate(pcmSamples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (sample in pcmSamples) {
            bb.putShort(sample)
            val a = abs(sample.toInt())
            if (a > maxAmp) maxAmp = a
        }
        val normAmp = (maxAmp / 32768f).coerceIn(0.05f, 1f)
        _liveAmplitude.value = normAmp
        synchronized(buf) {
            buf.write(bb.array())
            synchronized(waveformSamples) {
                if (waveformSamples.size < 64 || buf.size() % 3200 == 0) {
                    waveformSamples.add(normAmp)
                }
            }
        }
    }

    @Synchronized
    fun stopAndEncryptToVault(): Boolean {
        if (!_isRecording.value) return false
        _isRecording.value = false
        val wasVoiceMemo = _isVoiceMemoActive.value
        _isVoiceMemoActive.value = false
        _liveAmplitude.value = 0f

        directPcmJob?.cancel()
        directPcmJob = null

        val durationSec = ((System.currentTimeMillis() - startMillis) / 1000L).coerceAtLeast(1L)
        val number = activePhoneNumber
        val contact = activeContactName
        val transport = activeTransport
        val routeLabel = activeRouteLabel
        val recordedAt = startMillis
        val sampleRate = directPcmSampleRate

        val pcmBuffer = sipPcmBuffer
        if (pcmBuffer != null) {
            val rawPcm = synchronized(pcmBuffer) { pcmBuffer.toByteArray() }
            sipPcmBuffer = null
            if (rawPcm.isEmpty()) {
                _recordingStatusNote.value = "No audio captured"
                return false
            }

            val peaks = synchronized(waveformSamples) { downsamplePeaks(waveformSamples.toList()) }
            scope.launch {
                runCatching {
                    val wavTmp = File(context.cacheDir, "rec_${UUID.randomUUID()}.wav")
                    writeWavFile(wavTmp, rawPcm, sampleRate = sampleRate)
                    val encName = "vault_${recordedAt}_${UUID.randomUUID().toString().take(6)}.wav.enc"
                    val encFile = secureStorage.encryptAndStoreRecording(wavTmp, encName)
                    wavTmp.delete()

                    vaultDao.insertRecording(
                        VaultRecordingEntity(
                            phoneNumber = number,
                            contactName = contact,
                            transport = transport,
                            carrierOrAccountLabel = routeLabel,
                            timestampMillis = recordedAt,
                            durationSeconds = durationSec,
                            encryptedFileName = encName,
                            fileSizeBytes = encFile.length(),
                            notes = "",
                            tagsCsv = if (wasVoiceMemo) "VoiceMemo" else "VoIP,Auto",
                            waveformCsv = peaks.joinToString(",") { "%.2f".format(it) }
                        )
                    )
                    _recordingStatusNote.value = "Saved encrypted recording to Vault"
                }.onFailure { err ->
                    Log.e(TAG, "Failed to encrypt WAV recording", err)
                    _recordingStatusNote.value = "Vault save failed: ${err.localizedMessage ?: "Error"}"
                }
            }
            return true
        } else {
            val recorder = simMediaRecorder
            simMediaRecorder = null
            val tmpFile = tempPlainFile
            tempPlainFile = null
            runCatching {
                recorder?.stop()
            }.onFailure { err ->
                Log.w(TAG, "MediaRecorder stop warning: ${err.message}")
            }
            runCatching { recorder?.release() }

            if (tmpFile != null && tmpFile.exists() && tmpFile.length() > 128) {
                val syntheticPeaks = List(32) { idx ->
                    (0.2f + ((idx * 37) % 70) / 100f).coerceIn(0.15f, 0.95f)
                }
                scope.launch {
                    runCatching {
                        val encName = "vault_${recordedAt}_${UUID.randomUUID().toString().take(6)}.m4a.enc"
                        val encFile = secureStorage.encryptAndStoreRecording(tmpFile, encName)
                        tmpFile.delete()
                        vaultDao.insertRecording(
                            VaultRecordingEntity(
                                phoneNumber = number,
                                contactName = contact,
                                transport = transport,
                                carrierOrAccountLabel = routeLabel,
                                timestampMillis = recordedAt,
                                durationSeconds = durationSec,
                                encryptedFileName = encName,
                                fileSizeBytes = encFile.length(),
                                notes = "",
                                tagsCsv = routeLabel,
                                waveformCsv = syntheticPeaks.joinToString(",") { "%.2f".format(it) }
                            )
                        )
                        _recordingStatusNote.value = "Saved encrypted recording to Vault"
                    }.onFailure { err ->
                        Log.e(TAG, "Failed to encrypt M4A recording", err)
                        _recordingStatusNote.value = "Vault save failed: ${err.localizedMessage ?: "Error"}"
                    }
                }
                return true
            } else {
                runCatching { tmpFile?.delete() }
                _recordingStatusNote.value = "Recording too short or blocked by OS"
                return false
            }
        }
    }

    fun clearStatusNote() {
        _recordingStatusNote.value = null
    }

    private fun downsamplePeaks(raw: List<Float>, targetCount: Int = 36): List<Float> {
        if (raw.isEmpty()) return List(targetCount) { 0.2f }
        if (raw.size <= targetCount) return raw
        val step = raw.size.toFloat() / targetCount
        return List(targetCount) { i ->
            val idx = (i * step).toInt().coerceIn(0, raw.lastIndex)
            raw[idx]
        }
    }

    private fun writeWavFile(file: File, pcmData: ByteArray, sampleRate: Int) {
        val totalDataLen = pcmData.size + 36
        val byteRate = sampleRate * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(totalDataLen)
            put("WAVEfmt ".toByteArray())
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(sampleRate)
            putInt(byteRate)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(pcmData.size)
        }.array()

        FileOutputStream(file).use { out ->
            out.write(header)
            out.write(pcmData)
        }
    }

    companion object {
        private const val TAG = "SmartCallRecorder"
    }
}
