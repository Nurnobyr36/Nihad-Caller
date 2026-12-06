package com.example.service.telecom

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.TelecomManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.NihadCallerApp
import com.example.R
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
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

import android.media.Ringtone
import android.media.RingtoneManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.data.local.prefs.CallerNotesStore
import com.example.data.repository.MessagingRepository
import com.example.domain.model.MessageChannel
import com.example.domain.model.PostCallSummary
import dagger.Lazy

@Singleton
class CallStateOrchestrator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sipEngineManager: SipEngineManager,
    private val smartCallRecorder: SmartCallRecorder,
    private val callLogDao: CallLogDao,
    private val blockedNumberDao: BlockedNumberDao,
    private val appPreferences: AppPreferences,
    private val callerIdRepository: com.example.data.repository.CallerIdRepository,
    private val incomingCallAlertHelper: IncomingCallAlertHelper,
    private val callerNotesStore: CallerNotesStore,
    private val messagingRepositoryLazy: Lazy<MessagingRepository>,
    private val dualSimHelper: DualSimHelper
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val _activeCall = MutableStateFlow<ActiveCallState?>(null)
    val activeCall: StateFlow<ActiveCallState?> = _activeCall.asStateFlow()
    private val _lastEndedCallSummary = MutableStateFlow<PostCallSummary?>(null)
    val lastEndedCallSummary: StateFlow<PostCallSummary?> = _lastEndedCallSummary.asStateFlow()
    private val _callStatusEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val callStatusEvents: SharedFlow<String> = _callStatusEvents.asSharedFlow()
    val recordingStatusNote: StateFlow<String?> = smartCallRecorder.recordingStatusNote

    private val telecomCalls = mutableListOf<Call>()
    private val telecomCallTokens = java.util.IdentityHashMap<Call, String>()
    private var currentTelecomCall: Call? = null
    private var inCallServiceRef: InCallService? = null
    private var timerJob: Job? = null
    private var fakeCallScheduleJob: Job? = null
    private var activeRingtone: Ringtone? = null
    private var ringbackToneGenerator: ToneGenerator? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    init {
        scope.launch {
            sipEngineManager.callEvents.collect { event ->
                when (event) {
                    is SipCallEvent.IncomingCall -> {
                        val settings = appPreferences.settingsFlow.first()
                        val contactName = if (isRealPhoneNumber(event.remoteNumber)) lookupDeviceContactName(event.remoteNumber) else null
                        val profile = callerIdRepository.lookupNumber(event.remoteNumber, fallbackContactName = contactName)
                        val isPrivateOrUnknown = !isRealPhoneNumber(event.remoteNumber)
                        val prefixBlocked = isPrefixBlocked(event.remoteNumber, settings.blockedPrefixesCsv)
                        val blocked = (isRealPhoneNumber(event.remoteNumber) &&
                            blockedNumberDao.isBlockedAny(MessagingRepository.addressVariants(event.remoteNumber))) ||
                            (settings.autoBlockSpamEnabled && profile?.isSpam == true && profile.spamScore >= 80) ||
                            prefixBlocked ||
                            (settings.blockUnknownPrivateCalls && isPrivateOrUnknown)
                        if (blocked) {
                            sipEngineManager.hangupSipCall(event.callId)
                            _callStatusEvents.tryEmit("Shield Blocked Call: ${profile?.name ?: event.remoteNumber}")
                            logCall(
                                number = event.remoteNumber,
                                contactName = contactName ?: profile?.takeIf { it.isSpam || it.isVerified }?.name,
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
                            val dndSilence = settings.dndEnabled &&
                                NihadCallScreeningService.isWithinQuietHours(settings.dndStartHour, settings.dndEndHour) &&
                                contactName == null && profile?.isVerified != true
                            if (!dndSilence) {
                                startIncomingSipRingAlert()
                                incomingCallAlertHelper.startIncomingAlerts(
                                    displayName = contactName ?: profile?.takeIf { it.isVerified || it.isSpam }?.name,
                                    number = event.remoteNumber,
                                    announceName = settings.callerNameAnnouncerEnabled,
                                    flashOnCall = settings.flashOnCallEnabled,
                                    flipToSilence = settings.flipToSilenceEnabled,
                                    onFlipSilence = { silenceIncomingRinger() }
                                )
                            }
                            launchInCallActivity()
                        }
                    }
                    is SipCallEvent.OutgoingRinging -> {
                        if (event.hasEarlyMedia) {
                            stopOutgoingRingbackTone()
                        } else {
                            requestCallAudioFocus()
                            startOutgoingRingbackTone()
                        }
                    }
                    is SipCallEvent.CallConnected -> {
                        stopIncomingSipRingAlert()
                        stopOutgoingRingbackTone()
                        requestCallAudioFocus()
                        audioManager?.mode = AudioManager.MODE_IN_COMMUNICATION
                        syncFromSipState()
                        startTimer()
                        evaluateAutoRecord()
                    }
                    is SipCallEvent.CallEnded -> {
                        stopIncomingSipRingAlert()
                        stopOutgoingRingbackTone()
                        val wasConnected = _activeCall.value?.connectedAtMillis != null
                        val reason = event.reason.trim()
                        if (reason.isNotBlank() &&
                            reason != "Call ended" &&
                            !(wasConnected && reason == "Remote hangup")
                        ) {
                            _callStatusEvents.tryEmit("SIP Call: $reason")
                        }
                        finalizeCall()
                    }
                }
            }
        }
        scope.launch {
            _activeCall
                .distinctUntilChanged { old, new ->
                    old?.callId == new?.callId &&
                        old?.stage == new?.stage &&
                        old?.isMuted == new?.isMuted &&
                        old?.number == new?.number &&
                        old?.contactName == new?.contactName &&
                        old?.callerIdProfile?.name == new?.callerIdProfile?.name &&
                        old?.routeLabel == new?.routeLabel &&
                        old?.connectedAtMillis == new?.connectedAtMillis
                }
                .collect { call ->
                    syncOngoingCallNotification(call)
                }
        }
    }

    private fun syncOngoingCallNotification(call: ActiveCallState?) {
        val mgr = context.getSystemService(NotificationManager::class.java) ?: return
        if (call == null || call.stage == ActiveCallStage.ENDED) {
            mgr.cancel(ONGOING_CALL_NOTIFICATION_ID)
            mgr.cancel(NihadInCallService.CALL_NOTIFICATION_ID)
            return
        }

        val returnIntent = Intent(context, InCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        }
        val returnPending = PendingIntent.getActivity(
            context,
            3201,
            returnIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val hangupPending = PendingIntent.getBroadcast(
            context,
            3202,
            Intent(context, CallActionReceiver::class.java).apply { action = CallActionReceiver.ACTION_REJECT },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val mutePending = PendingIntent.getBroadcast(
            context,
            3203,
            Intent(context, CallActionReceiver::class.java).apply { action = CallActionReceiver.ACTION_MUTE },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        if (call.stage == ActiveCallStage.RINGING_INCOMING) {
            val answerPending = PendingIntent.getBroadcast(
                context,
                3204,
                Intent(context, CallActionReceiver::class.java).apply { action = CallActionReceiver.ACTION_ANSWER },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val resolvedName = resolveMeaningfulDisplayName(call)
            val displayNumber = call.number.ifBlank { "Unknown Number" }
            val notifTitle = resolvedName ?: displayNumber
            val notifBody = buildString {
                if (resolvedName != null && resolvedName != displayNumber) {
                    append(displayNumber)
                    append(" · ")
                }
                append("Incoming ${call.routeLabel} Call")
                val op = call.callerIdProfile?.operatorOrRegion.orEmpty()
                if (op.isNotBlank() && resolvedName == null) {
                    append(" · ")
                    append(op)
                }
            }
            val incomingNotif = NotificationCompat.Builder(context, NihadCallerApp.CHANNEL_CALLS)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(notifTitle)
                .setContentText(notifBody)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(Notification.CATEGORY_CALL)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setFullScreenIntent(returnPending, true)
                .setContentIntent(returnPending)
                .addAction(0, "Answer", answerPending)
                .addAction(0, "Decline", hangupPending)
                .build()
            mgr.notify(NihadInCallService.CALL_NOTIFICATION_ID, incomingNotif)
            mgr.cancel(ONGOING_CALL_NOTIFICATION_ID)
            return
        }

        mgr.cancel(NihadInCallService.CALL_NOTIFICATION_ID)
        val resolvedName = resolveMeaningfulDisplayName(call)
        val displayNumber = call.number.ifBlank { "Unknown Number" }
        val titleName = resolvedName ?: displayNumber
        val statusLine = when (call.stage) {
            ActiveCallStage.DIALING -> buildString {
                if (resolvedName != null && resolvedName != displayNumber) append("$displayNumber · ")
                append("Calling via ${call.routeLabel} · Tap to return")
            }
            ActiveCallStage.HOLDING -> buildString {
                if (resolvedName != null && resolvedName != displayNumber) append("$displayNumber · ")
                append("On Hold · ${call.routeLabel} · Tap to return")
            }
            ActiveCallStage.ACTIVE -> buildString {
                if (resolvedName != null && resolvedName != displayNumber) append("$displayNumber · ")
                append("Ongoing · ")
                append(call.routeLabel)
                if (call.isMuted) append(" · Muted")
                append(" · Tap to return")
            }
            else -> "Call in progress"
        }

        val ongoingBuilder = NotificationCompat.Builder(context, NihadCallerApp.CHANNEL_ONGOING_CALL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(titleName)
            .setContentText(statusLine)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(Notification.CATEGORY_CALL)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(returnPending)
            .addAction(0, if (call.isMuted) "Unmute" else "Mute", mutePending)
            .addAction(0, "Hang Up", hangupPending)

        if (call.stage == ActiveCallStage.ACTIVE && call.connectedAtMillis != null) {
            ongoingBuilder.setUsesChronometer(true).setWhen(call.connectedAtMillis)
        }

        mgr.notify(ONGOING_CALL_NOTIFICATION_ID, ongoingBuilder.build())
    }

    private fun startIncomingSipRingAlert() {
        runCatching {
            stopIncomingSipRingAlert()
            val ringUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            activeRingtone = RingtoneManager.getRingtone(context, ringUri)?.apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    isLooping = true
                }
                play()
            }
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            val pattern = longArrayOf(0L, 600L, 500L, 600L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(pattern, 0)
            }
        }
    }

    private fun stopIncomingSipRingAlert() {
        incomingCallAlertHelper.stopAllAlerts()
        runCatching {
            activeRingtone?.stop()
            activeRingtone = null
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.cancel()
        }
    }

    private fun startOutgoingRingbackTone() {
        runCatching {
            stopOutgoingRingbackTone()
            audioManager?.mode = AudioManager.MODE_IN_COMMUNICATION
            ringbackToneGenerator = ToneGenerator(AudioManager.STREAM_VOICE_CALL, 70).apply {
                startTone(ToneGenerator.TONE_SUP_RINGTONE)
            }
        }
    }

    private fun stopOutgoingRingbackTone() {
        runCatching {
            ringbackToneGenerator?.stopTone()
            ringbackToneGenerator?.release()
            ringbackToneGenerator = null
        }
    }

    private fun requestCallAudioFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .build()
                    .also { audioFocusRequest = it }
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    null,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                )
            }
        }
    }

    private fun abandonCallAudioFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        }
    }

    fun scheduleFakeIncomingCall(callerName: String, callerNumber: String, delaySeconds: Int) {
        val cleanName = callerName.trim().ifBlank { "Office Boss" }
        val cleanNum = callerNumber.trim().ifBlank { "+8801711000999" }
        val waitSec = delaySeconds.coerceIn(2, 300)
        fakeCallScheduleJob?.cancel()
        _callStatusEvents.tryEmit("Fake call from $cleanName scheduled in ${waitSec}s")
        fakeCallScheduleJob = scope.launch {
            delay(waitSec * 1000L)
            if (_activeCall.value != null) return@launch
            val settings = appPreferences.settingsFlow.first()
            val profile = callerIdRepository.lookupNumber(cleanNum, fallbackContactName = cleanName)
            _activeCall.value = ActiveCallState(
                callId = "fake_${System.currentTimeMillis()}",
                number = cleanNum,
                contactName = cleanName,
                transport = CallTransport.SIM_1,
                routeLabel = "SIM 1 · HD",
                stage = ActiveCallStage.RINGING_INCOMING,
                isIncoming = true,
                isHdVoice = true,
                callerIdProfile = profile,
                stickyNote = callerNotesStore.getNote(cleanNum),
                isFakeCall = true
            )
            startIncomingSipRingAlert()
            incomingCallAlertHelper.startIncomingAlerts(
                displayName = cleanName,
                number = cleanNum,
                announceName = settings.callerNameAnnouncerEnabled,
                flashOnCall = settings.flashOnCallEnabled,
                flipToSilence = settings.flipToSilenceEnabled,
                onFlipSilence = { silenceIncomingRinger() }
            )
            launchInCallActivity()
        }
    }

    fun dismissPostCallSummary() {
        _lastEndedCallSummary.value = null
    }

    fun attachInCallService(service: InCallService?) {
        inCallServiceRef = service
    }

    fun onTelecomCallAdded(call: Call) {
        val number = extractTelecomNumber(call)
        val hasRealNumber = isRealPhoneNumber(number)
        val initialDisplayName = extractTelecomDisplayName(call, number)
        scope.launch {
            val settings = appPreferences.settingsFlow.first()
            val savedContactName = if (hasRealNumber) lookupDeviceContactName(number) else null
            val resolvedName = savedContactName ?: initialDisplayName
            val profile = if (hasRealNumber) {
                callerIdRepository.lookupNumber(number, fallbackContactName = resolvedName)
            } else null
            val shouldBlock = (hasRealNumber && (
                blockedNumberDao.isBlockedAny(MessagingRepository.addressVariants(number)) ||
                    isPrefixBlocked(number, settings.blockedPrefixesCsv) ||
                    (settings.autoBlockSpamEnabled && profile?.isSpam == true && profile.spamScore >= 80)
                )) || (settings.blockUnknownPrivateCalls && !hasRealNumber)
            if (shouldBlock) {
                call.disconnect()
                _callStatusEvents.tryEmit("Shield Blocked Call: ${profile?.name ?: number}")
                logCall(
                    number = number,
                    contactName = resolvedName ?: profile?.takeIf { it.isSpam || it.isVerified }?.name,
                    direction = CallDirection.BLOCKED,
                    transport = CallTransport.SIM_1,
                    simSlot = 0,
                    label = "Blocked Call",
                    sipAccountId = null,
                    durationSec = 0L,
                    isSpam = true,
                    hasRec = false
                )
                return@launch
            }
            if (!telecomCalls.contains(call)) {
                telecomCalls.add(call)
            }
            call.registerCallback(telecomCallback)

            val existingPrimary = currentTelecomCall
            val isSecondaryWaiting = existingPrimary != null &&
                existingPrimary != call &&
                getTelecomCallState(existingPrimary) != Call.STATE_DISCONNECTED

            if (!isSecondaryWaiting) {
                currentTelecomCall = call
                updateStateFromTelecom(call, preResolvedContactName = resolvedName, preResolvedProfile = profile)
            } else {
                // Keep primary call active/displayed while updating waiting secondary indicator
                existingPrimary?.let { updateStateFromTelecom(it) }
            }

            if (getTelecomCallState(call) == Call.STATE_RINGING) {
                val dndSilence = settings.dndEnabled &&
                    NihadCallScreeningService.isWithinQuietHours(settings.dndStartHour, settings.dndEndHour) &&
                    savedContactName == null && profile?.isVerified != true
                if (!dndSilence) {
                    incomingCallAlertHelper.startIncomingAlerts(
                        displayName = resolvedName ?: profile?.takeIf { it.isFromContacts || it.isVerified || it.isSpam }?.name,
                        number = number,
                        announceName = settings.callerNameAnnouncerEnabled && !isSecondaryWaiting,
                        flashOnCall = settings.flashOnCallEnabled && !isSecondaryWaiting,
                        flipToSilence = settings.flipToSilenceEnabled,
                        onFlipSilence = { silenceIncomingRinger() }
                    )
                }
            }
            launchInCallActivity()
        }
    }

    fun onTelecomCallRemoved(call: Call) {
        call.unregisterCallback(telecomCallback)
        telecomCalls.remove(call)
        telecomCallTokens.remove(call)
        val remaining = telecomCalls.firstOrNull { getTelecomCallState(it) != Call.STATE_DISCONNECTED }
        if (currentTelecomCall == call) {
            if (remaining != null) {
                currentTelecomCall = remaining
                if (getTelecomCallState(remaining) == Call.STATE_HOLDING) {
                    runCatching { remaining.unhold() }
                }
                updateStateFromTelecom(remaining)
            } else {
                currentTelecomCall = null
                finalizeCall()
            }
        } else {
            currentTelecomCall?.let { updateStateFromTelecom(it) }
        }
    }

    private val telecomCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            val primary = currentTelecomCall
            if (call == primary) {
                updateStateFromTelecom(call)
                if (state == Call.STATE_ACTIVE) {
                    incomingCallAlertHelper.stopAllAlerts()
                    startTimer()
                    evaluateAutoRecord()
                } else if (state == Call.STATE_DISCONNECTED) {
                    incomingCallAlertHelper.stopAllAlerts()
                    val nextCall = telecomCalls.firstOrNull { it != call && getTelecomCallState(it) != Call.STATE_DISCONNECTED }
                    if (nextCall != null) {
                        telecomCalls.remove(call)
                        currentTelecomCall = nextCall
                        if (getTelecomCallState(nextCall) == Call.STATE_HOLDING) {
                            runCatching { nextCall.unhold() }
                        }
                        updateStateFromTelecom(nextCall)
                    } else {
                        finalizeCall()
                    }
                }
            } else {
                // Secondary call changed state (e.g. disconnected or became active after swap)
                if (state == Call.STATE_ACTIVE && primary != null && getTelecomCallState(primary) == Call.STATE_HOLDING) {
                    currentTelecomCall = call
                    updateStateFromTelecom(call)
                } else {
                    primary?.let { updateStateFromTelecom(it) }
                }
            }
        }

        override fun onDetailsChanged(call: Call, details: Call.Details) {
            currentTelecomCall?.let { updateStateFromTelecom(it) }
        }
    }

    private fun updateStateFromTelecom(
        call: Call,
        preResolvedContactName: String? = null,
        preResolvedProfile: com.example.domain.model.CallerIdProfile? = null
    ) {
        val extractedNumber = extractTelecomNumber(call)
        val existing = _activeCall.value
        val number = if (isRealPhoneNumber(extractedNumber)) {
            extractedNumber
        } else {
            existing?.number?.takeIf { isRealPhoneNumber(it) } ?: extractedNumber
        }
        val rawState = getTelecomCallState(call)
        val stage = when (rawState) {
            Call.STATE_RINGING -> ActiveCallStage.RINGING_INCOMING
            Call.STATE_DIALING, Call.STATE_CONNECTING -> ActiveCallStage.DIALING
            Call.STATE_ACTIVE -> ActiveCallStage.ACTIVE
            Call.STATE_HOLDING -> ActiveCallStage.HOLDING
            Call.STATE_DISCONNECTED -> ActiveCallStage.ENDED
            else -> ActiveCallStage.DIALING
        }
        val slotHint = if (dualSimHelper.isSlotTwoAccountId(call.details?.accountHandle?.id)) 1 else 0
        val transport = if (slotHint == 1) CallTransport.SIM_2 else CallTransport.SIM_1
        val creationTime = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            call.details?.creationTimeMillis?.takeIf { it > 0L } ?: System.currentTimeMillis()
        } else {
            System.currentTimeMillis()
        }
        val telecomDisplayName = extractTelecomDisplayName(call, number)
        val resolvedContactName = preResolvedContactName?.takeIf { it.isNotBlank() }
            ?: telecomDisplayName
            ?: existing?.takeIf { it.number == number }?.contactName?.takeIf { it.isNotBlank() }

        val secondaryCall = telecomCalls.firstOrNull {
            it != call && getTelecomCallState(it) != Call.STATE_DISCONNECTED
        }
        val secondaryNum = secondaryCall?.let { extractTelecomNumber(it) }
        val secondaryName = secondaryCall?.let { extractTelecomDisplayName(it, secondaryNum.orEmpty()) }
        val secondaryLabel = if (secondaryCall != null) {
            val secState = getTelecomCallState(secondaryCall)
            val base = secondaryName ?: secondaryNum ?: "Second Call"
            when (secState) {
                Call.STATE_RINGING -> "Waiting: $base"
                Call.STATE_HOLDING -> "On Hold: $base"
                else -> base
            }
        } else null
        val isSecRinging = secondaryCall != null && getTelecomCallState(secondaryCall) == Call.STATE_RINGING
        val canMerge = secondaryCall != null && !isSecRinging &&
            ((call.details?.callCapabilities ?: 0) and Call.Details.CAPABILITY_MERGE_CONFERENCE) != 0

        val callToken = telecomCallTokens.getOrPut(call) { "tel_${System.nanoTime()}" }
        val isSameCall = existing?.callId == callToken
        _activeCall.value = ActiveCallState(
            callId = callToken,
            number = number,
            contactName = resolvedContactName,
            transport = transport,
            routeLabel = "SIM ${slotHint + 1}",
            simSlotIndex = slotHint,
            stage = stage,
            isIncoming = if (isSameCall) existing!!.isIncoming else (rawState == Call.STATE_RINGING),
            isMuted = existing?.isMuted ?: false,
            isHold = stage == ActiveCallStage.HOLDING,
            isRecording = smartCallRecorder.isRecording.value,
            isHdVoice = true,
            audioRoute = existing?.audioRoute ?: AudioRoute.EARPIECE,
            connectedAtMillis = if (stage == ActiveCallStage.ACTIVE) {
                existing?.takeIf { isSameCall }?.connectedAtMillis ?: System.currentTimeMillis()
            } else existing?.takeIf { isSameCall }?.connectedAtMillis,
            startedAtMillis = existing?.takeIf { isSameCall }?.startedAtMillis ?: creationTime,
            elapsedSeconds = existing?.takeIf { isSameCall }?.elapsedSeconds ?: 0L,
            callerIdProfile = preResolvedProfile ?: existing?.takeIf { isSameCall }?.callerIdProfile,
            stickyNote = callerNotesStore.getNote(number),
            hasSecondaryCall = secondaryCall != null,
            secondaryCallerLabel = secondaryLabel,
            isSecondaryRinging = isSecRinging,
            canMergeCalls = canMerge
        )
        if (isRealPhoneNumber(number)) {
            scope.launch {
                val deviceContactName = resolvedContactName ?: lookupDeviceContactName(number)
                val profile = preResolvedProfile ?: callerIdRepository.lookupNumber(
                    rawNumber = number,
                    fallbackContactName = deviceContactName
                )
                val current = _activeCall.value
                if (current != null && current.number == number) {
                    val authoritativeName = current.contactName?.takeIf { it.isNotBlank() }
                        ?: deviceContactName
                        ?: profile?.let { meaningfulProfileName(it) }
                    _activeCall.value = current.copy(
                        contactName = authoritativeName,
                        callerIdProfile = profile ?: current.callerIdProfile
                    )
                }
            }
        }
    }

    fun syncFromSipState() {
        val sipState = sipEngineManager.activeSipCall.value ?: return
        val existingProfile = _activeCall.value?.callerIdProfile
        val cleanExistingContact = sipState.contactName?.takeIf { it.isNotBlank() }
            ?: _activeCall.value?.contactName?.takeIf { it.isNotBlank() }
        _activeCall.value = sipState.copy(
            contactName = cleanExistingContact,
            isRecording = smartCallRecorder.isRecording.value,
            audioRoute = _activeCall.value?.audioRoute ?: AudioRoute.EARPIECE,
            elapsedSeconds = _activeCall.value?.elapsedSeconds ?: 0L,
            callerIdProfile = existingProfile,
            stickyNote = callerNotesStore.getNote(sipState.number)
        )
        if (isRealPhoneNumber(sipState.number)) {
            scope.launch {
                val deviceContactName = cleanExistingContact ?: lookupDeviceContactName(sipState.number)
                val profile = callerIdRepository.lookupNumber(
                    rawNumber = sipState.number,
                    fallbackContactName = deviceContactName
                )
                val current = _activeCall.value
                if (current != null && current.number == sipState.number) {
                    val authoritativeName = current.contactName?.takeIf { it.isNotBlank() }
                        ?: deviceContactName
                        ?: profile?.let { meaningfulProfileName(it) }
                    _activeCall.value = current.copy(
                        contactName = authoritativeName,
                        callerIdProfile = profile ?: current.callerIdProfile
                    )
                }
            }
        }
    }

    private suspend fun lookupDeviceContactName(rawNumber: String): String? =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            if (!isRealPhoneNumber(rawNumber)) return@withContext null
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                return@withContext null
            }
            runCatching {
                val lookupUri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(rawNumber)
                )
                context.contentResolver.query(
                    lookupUri,
                    arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getString(0)?.trim()?.takeIf { it.isNotBlank() }
                    } else null
                }
            }.getOrNull()
        }

    private fun resolveMeaningfulDisplayName(call: ActiveCallState): String? {
        val direct = call.contactName?.trim()?.takeIf { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) }
        if (direct != null) return direct
        return call.callerIdProfile?.let { meaningfulProfileName(it) }
    }

    private fun meaningfulProfileName(profile: com.example.domain.model.CallerIdProfile): String? {
        val name = profile.name.trim()
        if (name.isBlank() || name.startsWith("Unknown", ignoreCase = true)) return null
        if (!profile.isFromContacts && !profile.isVerified && !profile.isSpam) return null
        if (name.equals(profile.operatorOrRegion.trim(), ignoreCase = true)) return null
        return name
    }

    fun reportCurrentCallerAsSpam() {
        val call = _activeCall.value ?: return
        scope.launch {
            val updated = callerIdRepository.tagOrReportCaller(
                rawNumber = call.number,
                name = call.contactName ?: "Reported Spam",
                category = com.example.domain.model.CallerIdCategory.SPAM,
                isSpam = true,
                alsoBlock = true
            )
            _activeCall.value = _activeCall.value?.copy(callerIdProfile = updated)
            _callStatusEvents.tryEmit("Reported & blocked ${call.number} as Spam")
        }
    }

    fun launchInCallActivity() {
        val intent = Intent(context, InCallActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            )
        }
        runCatching { context.startActivity(intent) }
    }

    @SuppressLint("MissingPermission")
    fun silenceIncomingRinger() {
        stopIncomingSipRingAlert()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                (context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager)?.silenceRinger()
            }
        }
    }

    fun answerWaitingCall() {
        stopIncomingSipRingAlert()
        val waiting = telecomCalls.firstOrNull {
            it != currentTelecomCall && getTelecomCallState(it) == Call.STATE_RINGING
        } ?: return
        runCatching {
            currentTelecomCall?.let {
                if (getTelecomCallState(it) == Call.STATE_ACTIVE) it.hold()
            }
            waiting.answer(0)
            currentTelecomCall = waiting
            updateStateFromTelecom(waiting)
        }
    }

    fun declineWaitingCall() {
        stopIncomingSipRingAlert()
        val waiting = telecomCalls.firstOrNull {
            it != currentTelecomCall && getTelecomCallState(it) == Call.STATE_RINGING
        } ?: return
        runCatching { waiting.reject(false, null) }
    }

    fun swapCalls() {
        val primary = currentTelecomCall ?: return
        val secondary = telecomCalls.firstOrNull {
            it != primary && getTelecomCallState(it) != Call.STATE_DISCONNECTED
        } ?: return
        runCatching {
            if (getTelecomCallState(primary) == Call.STATE_ACTIVE) primary.hold()
            if (getTelecomCallState(secondary) == Call.STATE_HOLDING) secondary.unhold()
            currentTelecomCall = secondary
            updateStateFromTelecom(secondary)
        }
    }

    fun mergeCalls() {
        val primary = currentTelecomCall ?: return
        val secondary = telecomCalls.firstOrNull {
            it != primary && getTelecomCallState(it) != Call.STATE_DISCONNECTED
        } ?: return
        runCatching {
            primary.conference(secondary)
            updateStateFromTelecom(primary)
        }
    }

    fun answerCall() {
        stopIncomingSipRingAlert()
        val call = _activeCall.value ?: return
        if (call.isFakeCall) {
            _activeCall.value = call.copy(
                stage = ActiveCallStage.ACTIVE,
                connectedAtMillis = System.currentTimeMillis()
            )
            startTimer()
            return
        }
        if (call.transport == CallTransport.SIP) {
            sipEngineManager.answerSipCall(call.callId)
            syncFromSipState()
            startTimer()
            evaluateAutoRecord()
        } else {
            currentTelecomCall?.answer(0)
        }
    }

    fun declineWithQuickReply(message: String) {
        val call = _activeCall.value ?: return
        val replyText = message.trim()
        if (call.isFakeCall) {
            endOrRejectCall(skipAutoReply = true)
            return
        }
        if (call.transport != CallTransport.SIP && currentTelecomCall != null && replyText.isNotEmpty()) {
            stopIncomingSipRingAlert()
            currentTelecomCall?.reject(true, replyText)
            _callStatusEvents.tryEmit("Quick Reply sent to ${call.contactName ?: call.number}")
            return
        }
        if (replyText.isNotEmpty()) {
            sendAutoReplyMessage(call, replyText, allowComposerFallback = true)
        }
        endOrRejectCall(skipAutoReply = true)
    }

    fun endOrRejectCall(skipAutoReply: Boolean = false) {
        stopIncomingSipRingAlert()
        val call = _activeCall.value ?: return
        if (call.isFakeCall) {
            timerJob?.cancel()
            _activeCall.value = null
            return
        }
        if (!skipAutoReply && call.stage == ActiveCallStage.RINGING_INCOMING) {
            scope.launch {
                val settings = appPreferences.settingsFlow.first()
                if (settings.autoReplyBusyEnabled && settings.autoReplyMessage.isNotBlank()) {
                    sendAutoReplyMessage(call, settings.autoReplyMessage, allowComposerFallback = false)
                }
            }
        }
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

    private fun sendAutoReplyMessage(
        call: ActiveCallState,
        text: String,
        allowComposerFallback: Boolean = false
    ) {
        scope.launch {
            val channel = when (call.transport) {
                CallTransport.SIP -> MessageChannel.SIP_MESSAGE
                CallTransport.SIM_2 -> MessageChannel.SMS_SIM_2
                CallTransport.SIM_1 -> MessageChannel.SMS_SIM_1
            }
            runCatching {
                messagingRepositoryLazy.get().sendMessage(
                    address = call.number,
                    contactName = call.contactName,
                    body = text,
                    channel = channel,
                    sipAccountId = call.sipAccountId,
                    allowComposerFallback = allowComposerFallback
                )
                _callStatusEvents.tryEmit("Auto-Reply sent to ${call.contactName ?: call.number}")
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

    fun onTelecomAudioStateChanged(audioState: CallAudioState?) {
        val state = audioState ?: return
        val current = _activeCall.value ?: return
        if (current.transport == CallTransport.SIP) return
        val mappedRoute = when (state.route) {
            CallAudioState.ROUTE_SPEAKER -> AudioRoute.SPEAKER
            CallAudioState.ROUTE_BLUETOOTH -> AudioRoute.BLUETOOTH
            else -> AudioRoute.EARPIECE
        }
        _activeCall.value = current.copy(
            isMuted = state.isMuted,
            audioRoute = mappedRoute
        )
    }

    fun toggleSpeaker() {
        val call = _activeCall.value ?: return
        val nextRoute = if (call.audioRoute == AudioRoute.SPEAKER) AudioRoute.EARPIECE else AudioRoute.SPEAKER
        if (call.transport != CallTransport.SIP && inCallServiceRef != null) {
            val telecomRoute = if (nextRoute == AudioRoute.SPEAKER) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_EARPIECE
            inCallServiceRef?.setAudioRoute(telecomRoute)
        } else {
            audioManager?.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            audioManager?.stopBluetoothSco()
            @Suppress("DEPRECATION")
            audioManager?.isBluetoothScoOn = false
            @Suppress("DEPRECATION")
            audioManager?.isSpeakerphoneOn = (nextRoute == AudioRoute.SPEAKER)
        }
        _activeCall.value = call.copy(audioRoute = nextRoute)
    }

    fun toggleBluetooth() {
        val call = _activeCall.value ?: return
        val nextRoute = if (call.audioRoute == AudioRoute.BLUETOOTH) AudioRoute.EARPIECE else AudioRoute.BLUETOOTH
        if (call.transport != CallTransport.SIP && inCallServiceRef != null) {
            val telecomRoute = if (nextRoute == AudioRoute.BLUETOOTH) CallAudioState.ROUTE_BLUETOOTH else CallAudioState.ROUTE_EARPIECE
            inCallServiceRef?.setAudioRoute(telecomRoute)
        } else {
            runCatching {
                audioManager?.mode = AudioManager.MODE_IN_COMMUNICATION
                if (nextRoute == AudioRoute.BLUETOOTH) {
                    @Suppress("DEPRECATION")
                    audioManager?.isSpeakerphoneOn = false
                    @Suppress("DEPRECATION")
                    audioManager?.startBluetoothSco()
                    @Suppress("DEPRECATION")
                    audioManager?.isBluetoothScoOn = true
                } else {
                    @Suppress("DEPRECATION")
                    audioManager?.stopBluetoothSco()
                    @Suppress("DEPRECATION")
                    audioManager?.isBluetoothScoOn = false
                }
            }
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
        stopIncomingSipRingAlert()
        stopOutgoingRingbackTone()
        abandonCallAudioFocus()
        timerJob?.cancel()
        val wasRecording = smartCallRecorder.isRecording.value
        val hasValidRec = if (wasRecording) {
            smartCallRecorder.stopAndEncryptToVault()
        } else {
            false
        }
        runCatching {
            audioManager?.isMicrophoneMute = false
            @Suppress("DEPRECATION")
            audioManager?.stopBluetoothSco()
            @Suppress("DEPRECATION")
            audioManager?.isBluetoothScoOn = false
            @Suppress("DEPRECATION")
            audioManager?.isSpeakerphoneOn = false
            audioManager?.mode = AudioManager.MODE_NORMAL
        }
        val finished = _activeCall.value ?: return
        _activeCall.value = null
        val direction = when {
            finished.isIncoming && finished.connectedAtMillis == null -> CallDirection.MISSED
            finished.isIncoming -> CallDirection.INCOMING
            else -> CallDirection.OUTGOING
        }
        _lastEndedCallSummary.value = PostCallSummary(
            number = finished.number,
            contactName = finished.contactName,
            durationSeconds = finished.elapsedSeconds,
            direction = direction,
            transport = finished.transport,
            routeLabel = finished.routeLabel,
            callerIdProfile = finished.callerIdProfile
        )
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
                isSpam = finished.callerIdProfile?.isSpam == true,
                hasRec = hasValidRec,
                timestampMillis = finished.startedAtMillis
            )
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
        hasRec: Boolean,
        timestampMillis: Long = System.currentTimeMillis()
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
                timestampMillis = timestampMillis,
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

    companion object {
        const val ONGOING_CALL_NOTIFICATION_ID = 3102

        fun extractTelecomNumber(call: Call): String {
            val details = call.details
            val candidates = listOf(
                details?.handle?.schemeSpecificPart,
                details?.gatewayInfo?.originalAddress?.schemeSpecificPart,
                @Suppress("DEPRECATION")
                details?.intentExtras?.getString(TelecomManager.EXTRA_INCOMING_CALL_ADDRESS),
                details?.intentExtras?.getString(Intent.EXTRA_PHONE_NUMBER)
            )
            for (raw in candidates) {
                val decoded = raw?.let { runCatching { Uri.decode(it) }.getOrDefault(it) }?.trim().orEmpty()
                if (decoded.isNotBlank() && !decoded.equals("null", ignoreCase = true)) {
                    return decoded
                }
            }
            return when (details?.handlePresentation) {
                TelecomManager.PRESENTATION_RESTRICTED -> "Private Number"
                TelecomManager.PRESENTATION_PAYPHONE -> "Payphone"
                else -> "Unknown Number"
            }
        }

        fun extractTelecomDisplayName(call: Call, number: String): String? {
            val details = call.details ?: return null
            val normNum = number.replace(Regex("[^0-9]"), "")
            val rawCandidates = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    add(details.contactDisplayName)
                }
                add(details.callerDisplayName)
            }
            for (cand in rawCandidates) {
                val clean = cand?.trim().orEmpty()
                if (clean.isBlank()) continue
                if (clean.equals("Unknown", ignoreCase = true) || clean.equals("Unknown Number", ignoreCase = true)) continue
                if (clean.equals(number, ignoreCase = true)) continue
                val normCand = clean.replace(Regex("[^0-9]"), "")
                if (normNum.length >= 6 && normCand == normNum) continue
                return clean
            }
            return null
        }

        fun isRealPhoneNumber(number: String): Boolean {
            val clean = number.trim()
            if (clean.isBlank()) return false
            if (clean.equals("Unknown", ignoreCase = true) ||
                clean.equals("Unknown Number", ignoreCase = true) ||
                clean.equals("Private Number", ignoreCase = true) ||
                clean.equals("Payphone", ignoreCase = true)
            ) return false
            return clean.any { it.isDigit() } || clean.contains("@")
        }
        fun isPrefixBlocked(rawNumber: String, prefixesCsv: String): Boolean {
            if (prefixesCsv.isBlank()) return false
            val normalized = rawNumber.replace(Regex("[^+0-9]"), "")
            if (normalized.isBlank()) return false
            val normNoPlus = normalized.removePrefix("+")
            val prefixes = prefixesCsv
                .split(",", ";", "\n")
                .map { it.trim().replace(Regex("[^+0-9]"), "") }
                .filter { it.length >= 2 }
            return prefixes.any { pref ->
                val cleanPref = pref.removePrefix("+")
                normalized.startsWith(pref) || normNoPlus.startsWith(cleanPref) ||
                    (normNoPlus.startsWith("88") && normNoPlus.drop(2).startsWith(cleanPref))
            }
        }
    }
}
