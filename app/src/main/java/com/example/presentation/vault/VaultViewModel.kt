package com.example.presentation.vault

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.prefs.AppPreferences
import com.example.data.local.security.SecureStorageManager
import com.example.data.repository.VaultRepository
import com.example.domain.model.CallTransport
import com.example.domain.model.VaultRecording
import com.example.service.recorder.SmartCallRecorder
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class VaultFilter {
    ALL,
    SIP,
    SIM_1,
    SIM_2,
    TODAY
}

data class VaultUiState(
    val isUnlocked: Boolean = false,
    val hasPinConfigured: Boolean = false,
    val biometricEnabled: Boolean = true,
    val pinError: String? = null,
    val searchQuery: String = "",
    val activeFilter: VaultFilter = VaultFilter.ALL,
    val recordings: List<VaultRecording> = emptyList(),
    val playingRecordingId: Long? = null,
    val isPlaying: Boolean = false,
    val playbackProgress: Float = 0f,
    val playbackSpeed: Float = 1.0f,
    val isRecordingMemo: Boolean = false,
    val recordingElapsedSec: Long = 0L,
    val liveAmplitude: Float = 0f,
    val statusMessage: String? = null
)

@HiltViewModel
class VaultViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val vaultRepository: VaultRepository,
    private val secureStorage: SecureStorageManager,
    private val appPreferences: AppPreferences,
    private val smartCallRecorder: SmartCallRecorder
) : ViewModel() {

    private val _isUnlocked = MutableStateFlow(false)
    private val _hasPin = MutableStateFlow(secureStorage.hasVaultPin())
    private val _pinError = MutableStateFlow<String?>(null)
    private val _searchQuery = MutableStateFlow("")
    private val _activeFilter = MutableStateFlow(VaultFilter.ALL)
    private val _playingId = MutableStateFlow<Long?>(null)
    private val _isPlaying = MutableStateFlow(false)
    private val _playbackProgress = MutableStateFlow(0f)
    private val _playbackSpeed = MutableStateFlow(1.0f)
    private val _recordingElapsedSec = MutableStateFlow(0L)
    private val _localStatus = MutableStateFlow<String?>(null)

    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null
    private var memoTimerJob: Job? = null

    private val playbackState = combine(
        _playingId,
        _isPlaying,
        _playbackProgress,
        _playbackSpeed
    ) { id, playing, prog, speed ->
        PlaybackMeta(id, playing, prog, speed)
    }

    private val memoRecorderState = combine(
        smartCallRecorder.isVoiceMemoActive,
        _recordingElapsedSec,
        smartCallRecorder.liveAmplitude,
        smartCallRecorder.recordingStatusNote,
        _localStatus
    ) { active, elapsed, amp, recNote, localMsg ->
        MemoMeta(active, elapsed, amp, localMsg ?: recNote)
    }

    val uiState: StateFlow<VaultUiState> = combine(
        _isUnlocked,
        _hasPin,
        _pinError,
        _searchQuery,
        _activeFilter,
        vaultRepository.recordingsFlow,
        appPreferences.settingsFlow,
        playbackState,
        memoRecorderState
    ) { arr ->
        val unlocked = arr[0] as Boolean
        val hasPin = arr[1] as Boolean
        val pinErr = arr[2] as String?
        val query = arr[3] as String
        val filter = arr[4] as VaultFilter
        @Suppress("UNCHECKED_CAST")
        val allRecs = arr[5] as List<VaultRecording>
        val settings = arr[6] as com.example.data.local.prefs.UserSettings
        val pb = arr[7] as PlaybackMeta
        val memo = arr[8] as MemoMeta

        val startOfDay = System.currentTimeMillis() - 24L * 3600L * 1000L
        val filtered = allRecs.filter { rec ->
            val matchesFilter = when (filter) {
                VaultFilter.ALL -> true
                VaultFilter.SIP -> rec.transport == CallTransport.SIP
                VaultFilter.SIM_1 -> rec.transport == CallTransport.SIM_1
                VaultFilter.SIM_2 -> rec.transport == CallTransport.SIM_2
                VaultFilter.TODAY -> rec.timestampMillis >= startOfDay
            }
            val matchesQuery = query.isBlank() ||
                rec.phoneNumber.contains(query, ignoreCase = true) ||
                (rec.contactName?.contains(query, ignoreCase = true) == true) ||
                rec.notes.contains(query, ignoreCase = true) ||
                rec.tags.any { it.contains(query, ignoreCase = true) }
            matchesFilter && matchesQuery
        }

        VaultUiState(
            isUnlocked = unlocked,
            hasPinConfigured = hasPin,
            biometricEnabled = settings.biometricVaultEnabled,
            pinError = pinErr,
            searchQuery = query,
            activeFilter = filter,
            recordings = filtered,
            playingRecordingId = pb.id,
            isPlaying = pb.playing,
            playbackProgress = pb.progress,
            playbackSpeed = pb.speed,
            isRecordingMemo = memo.active,
            recordingElapsedSec = memo.elapsed,
            liveAmplitude = memo.amplitude,
            statusMessage = memo.message
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), VaultUiState())

    fun setupPin(pin: String) {
        if (pin.length < 4) {
            _pinError.value = "PIN must be at least 4 digits"
            return
        }
        secureStorage.setVaultPin(pin)
        _hasPin.value = true
        _pinError.value = null
        _isUnlocked.value = true
    }

    fun verifyPin(pin: String) {
        if (secureStorage.verifyVaultPin(pin)) {
            _pinError.value = null
            _isUnlocked.value = true
        } else {
            _pinError.value = "Incorrect PIN"
        }
    }

    fun unlockWithBiometric() {
        _pinError.value = null
        _isUnlocked.value = true
    }

    fun reportBiometricUnavailable(message: String) {
        _pinError.value = message
    }

    fun lockVault() {
        stopPlayback()
        if (smartCallRecorder.isVoiceMemoActive.value) {
            stopVoiceMemo()
        }
        secureStorage.clearTempExportCacheBlocking()
        _isUnlocked.value = false
    }

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun setFilter(filter: VaultFilter) {
        _activeFilter.value = filter
    }

    fun toggleVoiceMemo() {
        if (smartCallRecorder.isVoiceMemoActive.value) {
            stopVoiceMemo()
        } else {
            stopPlayback()
            _localStatus.value = null
            val started = smartCallRecorder.startVoiceMemoRecording("Voice Memo")
            if (started) {
                _recordingElapsedSec.value = 0L
                memoTimerJob?.cancel()
                memoTimerJob = viewModelScope.launch {
                    while (isActive && smartCallRecorder.isVoiceMemoActive.value) {
                        delay(1000L)
                        _recordingElapsedSec.value += 1L
                    }
                }
            }
        }
    }

    fun stopVoiceMemo() {
        memoTimerJob?.cancel()
        smartCallRecorder.stopAndEncryptToVault()
    }

    fun dismissStatus() {
        _localStatus.value = null
        smartCallRecorder.clearStatusNote()
    }

    fun togglePlayRecording(recording: VaultRecording) {
        if (_playingId.value == recording.id && mediaPlayer != null) {
            val mp = mediaPlayer!!
            if (mp.isPlaying) {
                mp.pause()
                _isPlaying.value = false
            } else {
                mp.start()
                _isPlaying.value = true
            }
            return
        }

        stopPlayback()
        viewModelScope.launch {
            runCatching {
                val audioMgr = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                audioMgr?.mode = AudioManager.MODE_NORMAL

                val decrypted = vaultRepository.decryptForPlayback(recording)
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    setDataSource(decrypted.absolutePath)
                    prepare()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        playbackParams = PlaybackParams().setSpeed(_playbackSpeed.value)
                    }
                    setOnCompletionListener {
                        _isPlaying.value = false
                        _playbackProgress.value = 0f
                    }
                    start()
                }
                mediaPlayer = mp
                _playingId.value = recording.id
                _isPlaying.value = true
                _localStatus.value = null
                startProgressTracker()
            }.onFailure { err ->
                _localStatus.value = "Playback error: ${err.localizedMessage ?: "Unsupported audio"}"
            }
        }
    }

    fun cyclePlaybackSpeed() {
        val next = when (_playbackSpeed.value) {
            1.0f -> 1.5f
            1.5f -> 2.0f
            else -> 1.0f
        }
        _playbackSpeed.value = next
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                mediaPlayer?.let { mp ->
                    val wasPlaying = mp.isPlaying
                    mp.playbackParams = PlaybackParams().setSpeed(next)
                    if (!wasPlaying) mp.pause()
                }
            }
        }
    }

    fun seekTo(fraction: Float) {
        val mp = mediaPlayer ?: return
        val dur = mp.duration.takeIf { it > 0 } ?: return
        mp.seekTo((dur * fraction.coerceIn(0f, 1f)).toInt())
        _playbackProgress.value = fraction
    }

    fun updateNotesAndTags(recordingId: Long, notes: String, tagsCsv: String) {
        viewModelScope.launch {
            val tags = tagsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            vaultRepository.updateNotesAndTags(recordingId, notes, tags)
        }
    }

    fun shareRecording(context: Context, recording: VaultRecording) {
        viewModelScope.launch {
            runCatching {
                val uri = vaultRepository.createShareUri(recording)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "audio/*"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "Share Decrypted Recording"))
            }.onFailure { err ->
                _localStatus.value = "Share failed: ${err.localizedMessage}"
            }
        }
    }

    fun deleteRecording(recording: VaultRecording) {
        if (_playingId.value == recording.id) stopPlayback()
        viewModelScope.launch { vaultRepository.deleteRecording(recording) }
    }

    private fun startProgressTracker() {
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            while (isActive && mediaPlayer != null) {
                val mp = mediaPlayer ?: break
                val dur = mp.duration.takeIf { it > 0 } ?: 1
                _playbackProgress.value = (mp.currentPosition.toFloat() / dur).coerceIn(0f, 1f)
                delay(200L)
            }
        }
    }

    private fun stopPlayback() {
        progressJob?.cancel()
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        _playingId.value = null
        _isPlaying.value = false
        _playbackProgress.value = 0f
        secureStorage.clearTempExportCacheBlocking()
    }

    override fun onCleared() {
        stopPlayback()
        memoTimerJob?.cancel()
        secureStorage.clearTempExportCacheBlocking()
        super.onCleared()
    }

    private data class PlaybackMeta(
        val id: Long?,
        val playing: Boolean,
        val progress: Float,
        val speed: Float
    )

    private data class MemoMeta(
        val active: Boolean,
        val elapsed: Long,
        val amplitude: Float,
        val message: String?
    )
}
