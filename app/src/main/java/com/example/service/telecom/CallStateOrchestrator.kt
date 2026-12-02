package com.example.service.telecom

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import com.example.data.local.dao.BlockedNumberDao
import com.example.data.local.dao.CallLogDao
import com.example.data.local.entity.CallLogEntity
import com.example.data.local.prefs.AppPreferences
import com.example.domain.model.ActiveCallStage
import com.example.domain.model.ActiveCallState
import com.example.domain.model.AudioRoute
import com.example.domain.model.CallDirection
import com.example.domain.model.CallTransport
import com.example.domain.model.RecordingRule
import com.example.presentation.call.InCallActivity
import com.example.service.recorder.SmartCallRecorder
import com.example.service.sip.SipCallEvent
import com.example.service.sip.SipEngineManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CallStateOrchestrator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sipEngineManager: SipEngineManager,
    private val smartCallRecorder: SmartCallRecorder,
    private val callLogDao: CallLogDao,
    private val blockedNumberDao: BlockedNumberDao,
    private val appPreferences: AppPreferences
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val _activeCall = MutableStateFlow<ActiveCallState?>(null)
    val activeCall: StateFlow<ActiveCallState?> = _activeCall.asStateFlow()
    val recordingStatusNote: StateFlow<String?> = smartCallRecorder.recordingStatusNote

    private var currentTelecomCall: Call? = null
    private var inCallServiceRef: InCallService? = null
    private var timerJob: Job? = null

    init {
        scope.launch {
            sipEngineManager.callEvents.collect { event ->
                when (event) {
                    is SipCallEvent.IncomingCall -> {
                        val blocked = blockedNumberDao.isBlocked(normalize(event.remoteNumber))
                        if (blocked) {
                            sipEngineManager.hangupSipCall(event.callId)
                            logCall(
                                number = event.remoteNumber,
                                contactName = null,
                                direction = CallDirection.BLOCKED,
                                transport = CallTransport.SIP,
                                simSlot = null,
                                label = event.accountLabel,
                                sipAccountId = event.accountId,
                                durationSec = 0L,
                                isSpam = true,
                                hasRec = false
                            )
                        } else {
                            syncFromSipState()
                            launchInCallActivity()
                        }
                    }
                    is SipCallEvent.CallConnected -> {
                        audioManager?.mode = AudioManager.MODE_IN_COMMUNICATION
                        syncFromSipState()
                        startTimer()
                        evaluateAutoRecord()
                    }
                    is SipCallEvent.CallEnded -> {
                        finalizeCall()
                    }
                }
            }
        }
    }

    fun attachInCallService(service: InCallService?) {
        inCallServiceRef = service
    }

    fun onTelecomCallAdded(call: Call) {
        val number = call.details?.handle?.schemeSpecificPart.orEmpty()
        scope.launch {
            if (number.isNotEmpty() && blockedNumberDao.isBlocked(normalize(number))) {
                call.disconnect()
                logCall(
                    number = number,
                    contactName = call.details?.callerDisplayName,
                    direction = CallDirection.BLOCKED,
                    transport = CallTransport.SIM_1,
                    simSlot = 0,
                    label = "Blocked SIM",
                    sipAccountId = null,
                    durationSec = 0L,
                    isSpam = true,
                    hasRec = false
                )
                return@launch
            }
            currentTelecomCall = call
            updateStateFromTelecom(call)
            call.registerCallback(telecomCallback)
            launchInCallActivity()
        }
    }

    fun onTelecomCallRemoved(call: Call) {
        call.unregisterCallback(telecomCallback)
        if (currentTelecomCall == call) {
            currentTelecomCall = null
            finalizeCall()
        }
    }

    private val telecomCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            updateStateFromTelecom(call)
            if (state == Call.STATE_ACTIVE) {
                startTimer()
                evaluateAutoRecord()
            } else if (state == Call.STATE_DISCONNECTED) {
                finalizeCall()
            }
        }
    }

    private fun updateStateFromTelecom(call: Call) {
        val number = call.details?.handle?.schemeSpecificPart ?: "Unknown"
        val rawState = getTelecomCallState(call)
        val stage = when (rawState) {
            Call.STATE_RINGING -> ActiveCallStage.RINGING_INCOMING
            Call.STATE_DIALING, Call.STATE_CONNECTING -> ActiveCallStage.DIALING
            Call.STATE_ACTIVE -> ActiveCallStage.ACTIVE
            Call.STATE_HOLDING -> ActiveCallStage.HOLDING
            Call.STATE_DISCONNECTED -> ActiveCallStage.ENDED
            else -> ActiveCallStage.DIALING
        }
        val slotHint = call.details?.accountHandle?.id?.let { if (it.contains("1")) 1 else 0 } ?: 0
        val transport = if (slotHint == 1) CallTransport.SIM_2 else CallTransport.SIM_1
        val existing = _activeCall.value
        val creationTime = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            call.details?.creationTimeMillis ?: System.currentTimeMillis()
        } else {
            System.currentTimeMillis()
        }
        _activeCall.value = ActiveCallState(
            callId = "tel_${number}_$creationTime",
            number = number,
            contactName = call.details?.callerDisplayName,
            transport = transport,
            routeLabel = "SIM ${slotHint + 1}",
            simSlotIndex = slotHint,
            stage = stage,
            isIncoming = rawState == Call.STATE_RINGING,
            isMuted = existing?.isMuted ?: false,
            isHold = stage == ActiveCallStage.HOLDING,
            isRecording = smartCallRecorder.isRecording.value,
            isHdVoice = true,
            audioRoute = existing?.audioRoute ?: AudioRoute.EARPIECE,
            connectedAtMillis = if (stage == ActiveCallStage.ACTIVE) existing?.connectedAtMillis ?: System.currentTimeMillis() else existing?.connectedAtMillis,
            elapsedSeconds = existing?.elapsedSeconds ?: 0L
        )
    }

    fun syncFromSipState() {
        val sipState = sipEngineManager.activeSipCall.value ?: return
        _activeCall.value = sipState.copy(
            isRecording = smartCallRecorder.isRecording.value,
            audioRoute = _activeCall.value?.audioRoute ?: AudioRoute.EARPIECE,
            elapsedSeconds = _activeCall.value?.elapsedSeconds ?: 0L
        )
    }

    fun launchInCallActivity() {
        val intent = Intent(context, InCallActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        runCatching { context.startActivity(intent) }
    }

    fun answerCall() {
        val call = _activeCall.value ?: return
        if (call.transport == CallTransport.SIP) {
            sipEngineManager.answerSipCall(call.callId)
            syncFromSipState()
            startTimer()
            evaluateAutoRecord()
        } else {
            currentTelecomCall?.answer(0)
        }
    }

    fun endOrRejectCall() {
        val call = _activeCall.value ?: return
        if (call.transport == CallTransport.SIP) {
            sipEngineManager.hangupSipCall(call.callId)
            finalizeCall()
        } else {
            if (call.stage == ActiveCallStage.RINGING_INCOMING) {
                currentTelecomCall?.reject(false, null)
            } else {
                currentTelecomCall?.disconnect()
            }
        }
    }

    fun toggleMute() {
        val call = _activeCall.value ?: return
        val next = !call.isMuted
        if (call.transport == CallTransport.SIP) {
            sipEngineManager.setSipMuted(call.callId, next)
        } else {
            inCallServiceRef?.setMuted(next)
            audioManager?.isMicrophoneMute = next
        }
        _activeCall.value = call.copy(isMuted = next)
    }

    fun toggleSpeaker() {
        val call = _activeCall.value ?: return
        val nextRoute = if (call.audioRoute == AudioRoute.SPEAKER) AudioRoute.EARPIECE else AudioRoute.SPEAKER
        if (inCallServiceRef != null) {
            val telecomRoute = if (nextRoute == AudioRoute.SPEAKER) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_EARPIECE
            inCallServiceRef?.setAudioRoute(telecomRoute)
        } else {
            audioManager?.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            audioManager?.isSpeakerphoneOn = (nextRoute == AudioRoute.SPEAKER)
        }
        _activeCall.value = call.copy(audioRoute = nextRoute)
    }

    fun toggleHold() {
        val call = _activeCall.value ?: return
        val nextHold = !call.isHold
        if (call.transport == CallTransport.SIP) {
            sipEngineManager.setSipHold(call.callId, nextHold)
        } else {
            if (nextHold) currentTelecomCall?.hold() else currentTelecomCall?.unhold()
        }
        _activeCall.value = call.copy(
            isHold = nextHold,
            stage = if (nextHold) ActiveCallStage.HOLDING else ActiveCallStage.ACTIVE
        )
    }

    fun sendDtmf(digit: Char) {
        val call = _activeCall.value ?: return
        if (call.transport == CallTransport.SIP) {
            sipEngineManager.sendSipDtmf(call.callId, digit)
        } else {
            currentTelecomCall?.playDtmfTone(digit)
            scope.launch {
                delay(180)
                currentTelecomCall?.stopDtmfTone()
            }
        }
    }

    fun toggleRecording() {
        val call = _activeCall.value ?: return
        if (smartCallRecorder.isRecording.value) {
            smartCallRecorder.stopAndEncryptToVault()
            _activeCall.value = call.copy(isRecording = false)
        } else {
            val started = smartCallRecorder.startRecording(
                callId = call.callId,
                phoneNumber = call.number,
                contactName = call.contactName,
                transport = call.transport,
                routeLabel = call.routeLabel
            )
            _activeCall.value = call.copy(isRecording = started)
        }
    }

    private fun evaluateAutoRecord() {
        val call = _activeCall.value ?: return
        scope.launch {
            val settings = appPreferences.settingsFlow.first()
            if (!settings.autoRecordEnabled) return@launch
            val shouldRecord = when (settings.recordingRule) {
                RecordingRule.ALL_CALLS -> true
                RecordingRule.SIP_ONLY -> call.transport == CallTransport.SIP
                RecordingRule.UNKNOWN_ONLY -> call.contactName.isNullOrBlank()
                RecordingRule.SPECIFIC_CONTACTS -> !call.contactName.isNullOrBlank()
                RecordingRule.MANUAL_ONLY -> false
            }
            if (shouldRecord && !smartCallRecorder.isRecording.value) {
                val started = smartCallRecorder.startRecording(
                    callId = call.callId,
                    phoneNumber = call.number,
                    contactName = call.contactName,
                    transport = call.transport,
                    routeLabel = call.routeLabel
                )
                _activeCall.value = _activeCall.value?.copy(isRecording = started)
            }
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive) {
                delay(1000L)
                val curr = _activeCall.value ?: break
                if (curr.stage == ActiveCallStage.ACTIVE || curr.stage == ActiveCallStage.HOLDING) {
                    _activeCall.value = curr.copy(
                        elapsedSeconds = curr.elapsedSeconds + 1L,
                        recordingSeconds = if (curr.isRecording) curr.recordingSeconds + 1L else curr.recordingSeconds
                    )
                }
            }
        }
    }

    private fun finalizeCall() {
        timerJob?.cancel()
        val wasRecording = smartCallRecorder.isRecording.value
        if (wasRecording) {
            smartCallRecorder.stopAndEncryptToVault()
        }
        runCatching {
            audioManager?.isMicrophoneMute = false
            @Suppress("DEPRECATION")
            audioManager?.isSpeakerphoneOn = false
            audioManager?.mode = AudioManager.MODE_NORMAL
        }
        val finished = _activeCall.value
        _activeCall.value = null
        if (finished != null) {
            val direction = when {
                finished.isIncoming && finished.connectedAtMillis == null -> CallDirection.MISSED
                finished.isIncoming -> CallDirection.INCOMING
                else -> CallDirection.OUTGOING
            }
            scope.launch(Dispatchers.IO) {
                logCall(
                    number = finished.number,
                    contactName = finished.contactName,
                    direction = direction,
                    transport = finished.transport,
                    simSlot = finished.simSlotIndex,
                    label = finished.routeLabel,
                    sipAccountId = finished.sipAccountId,
                    durationSec = finished.elapsedSeconds,
                    isSpam = false,
                    hasRec = wasRecording
                )
            }
        }
    }

    private suspend fun logCall(
        number: String,
        contactName: String?,
        direction: CallDirection,
        transport: CallTransport,
        simSlot: Int?,
        label: String,
        sipAccountId: Long?,
        durationSec: Long,
        isSpam: Boolean,
        hasRec: Boolean
    ) {
        callLogDao.insertCallLog(
            CallLogEntity(
                number = number,
                contactName = contactName,
                direction = direction,
                transport = transport,
                simSlotIndex = simSlot,
                carrierOrAccountLabel = label,
                sipAccountId = sipAccountId,
                timestampMillis = System.currentTimeMillis(),
                durationSeconds = durationSec,
                isSpam = isSpam,
                hasRecording = hasRec
            )
        )
    }

    private fun getTelecomCallState(call: Call): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            call.details?.state ?: Call.STATE_NEW
        } else {
            @Suppress("DEPRECATION")
            call.state
        }
    }

    private fun normalize(num: String): String = num.replace(Regex("[^+0-9]"), "")
}
