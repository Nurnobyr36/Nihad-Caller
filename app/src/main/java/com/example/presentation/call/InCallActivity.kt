package com.example.presentation.call

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.prefs.AppPreferences
import com.example.domain.model.ActiveCallStage
import com.example.domain.model.ActiveCallState
import com.example.domain.model.AppThemeMode
import com.example.domain.model.AudioRoute
import com.example.service.telecom.CallStateOrchestrator
import com.example.ui.theme.AmberSim2
import com.example.ui.theme.CrimsonRecord
import com.example.ui.theme.EmeraldRegistered
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NihadCallerTheme
import com.example.ui.theme.TealPulse
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class InCallActivity : ComponentActivity() {

    @Inject lateinit var orchestrator: CallStateOrchestrator
    @Inject lateinit var appPreferences: AppPreferences

    private var proximityWakeLock: PowerManager.WakeLock? = null

    private fun updateProximityLock(shouldLock: Boolean) {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            if (shouldLock) {
                if (proximityWakeLock == null && pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
                    proximityWakeLock = pm.newWakeLock(
                        PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                        "NihadCaller:InCallProximity"
                    )
                }
                val wl = proximityWakeLock
                if (wl != null && !wl.isHeld) {
                    wl.acquire(2 * 60 * 60 * 1000L) // max 2h safety timeout
                }
            } else {
                releaseProximityLock()
            }
        }
    }

    private fun releaseProximityLock() {
        runCatching {
            val wl = proximityWakeLock
            if (wl != null && wl.isHeld) {
                wl.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        releaseProximityLock()
    }

    override fun onDestroy() {
        releaseProximityLock()
        super.onDestroy()
    }

    private fun minimizeToDialer() {
        val intent = Intent(this, com.example.MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        runCatching { startActivity(intent) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        enableEdgeToEdge()
        setContent {
            val settings by appPreferences.settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            val callState by orchestrator.activeCall.collectAsStateWithLifecycle()
            val recordingNote by orchestrator.recordingStatusNote.collectAsStateWithLifecycle()

            BackHandler(enabled = callState != null) {
                minimizeToDialer()
            }

            LaunchedEffect(callState?.stage, callState?.audioRoute) {
                val active = callState
                if (active == null) {
                    releaseProximityLock()
                    finish()
                } else {
                    val earCall = active.audioRoute == AudioRoute.EARPIECE &&
                        (active.stage == ActiveCallStage.ACTIVE || active.stage == ActiveCallStage.DIALING)
                    updateProximityLock(earCall)
                }
            }

            NihadCallerTheme(themeMode = settings?.themeMode ?: AppThemeMode.DARK) {
                callState?.let { state ->
                    InCallScreen(
                        state = state,
                        recordingStatusNote = recordingNote,
                        onMinimize = { minimizeToDialer() },
                        onAnswer = { orchestrator.answerCall() },
                        onHangup = { orchestrator.endOrRejectCall() },
                        onDeclineWithQuickReply = { msg -> orchestrator.declineWithQuickReply(msg) },
                        onToggleMute = { orchestrator.toggleMute() },
                        onToggleSpeaker = { orchestrator.toggleSpeaker() },
                        onToggleBluetooth = { orchestrator.toggleBluetooth() },
                        onToggleHold = { orchestrator.toggleHold() },
                        onToggleRecord = { orchestrator.toggleRecording() },
                        onReportSpam = { orchestrator.reportCurrentCallerAsSpam() },
                        onSendDtmf = { orchestrator.sendDtmf(it) },
                        onAnswerWaiting = { orchestrator.answerWaitingCall() },
                        onDeclineWaiting = { orchestrator.declineWaitingCall() },
                        onSwapCalls = { orchestrator.swapCalls() },
                        onMergeCalls = { orchestrator.mergeCalls() }
                    )
                }
            }
        }
    }
}

@Composable
fun InCallScreen(
    state: ActiveCallState,
    recordingStatusNote: String? = null,
    onMinimize: () -> Unit = {},
    onAnswer: () -> Unit,
    onHangup: () -> Unit,
    onDeclineWithQuickReply: (String) -> Unit = {},
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleBluetooth: () -> Unit = {},
    onToggleHold: () -> Unit,
    onToggleRecord: () -> Unit,
    onReportSpam: () -> Unit = {},
    onSendDtmf: (Char) -> Unit,
    onAnswerWaiting: () -> Unit = {},
    onDeclineWaiting: () -> Unit = {},
    onSwapCalls: () -> Unit = {},
    onMergeCalls: () -> Unit = {}
) {
    var showDtmf by remember { mutableStateOf(false) }
    val pulse = rememberInfiniteTransition(label = "call_pulse")
    val ringScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.14f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "ring_scale"
    )
    val callerId = state.callerIdProfile
    val isSpamCall = callerId?.isSpam == true
    val isVerifiedCall = callerId?.isVerified == true && !isSpamCall

    val bgColors = when {
        isSpamCall -> listOf(
            Color(0xFF28080D),
            Color(0xFF1A0A12),
            Color(0xFF07080D)
        )
        else -> listOf(
            Color(0xFF07131F),
            Color(0xFF0C1D2E),
            Color(0xFF050A10)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(bgColors))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Status & Badges
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = Color.White.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onMinimize)
                            .testTag("incall_minimize_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Minimize call",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(2.dp))
                            Text(
                                text = "Hide",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    Surface(
                        color = TealPulse.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = state.routeLabel,
                            color = TealPulse,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }

                    if (state.isHdVoice) {
                        Surface(
                            color = EmeraldRegistered.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(50)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Hd,
                                    contentDescription = "HD Voice",
                                    tint = EmeraldRegistered,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "HD Voice",
                                    color = EmeraldRegistered,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }

                    val shieldTint = when {
                        isSpamCall -> CrimsonRecord
                        isVerifiedCall -> EmeraldRegistered
                        else -> Color(0xFF3B82F6)
                    }
                    Surface(
                        color = shieldTint.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = when {
                                isSpamCall -> "SPAM ALERT (${callerId?.spamScore ?: 85}%)"
                                isVerifiedCall -> "VERIFIED ID ✓"
                                else -> "CALLER ID"
                            },
                            color = shieldTint,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                Spacer(Modifier.height(22.dp))

                val cleanNumber = state.number.trim().ifBlank { "Unknown Number" }
                val meaningfulContactName = state.contactName
                    ?.trim()
                    ?.takeIf { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) }
                val meaningfulProfileName = callerId
                    ?.takeIf { it.isFromContacts || it.isVerified || it.isSpam }
                    ?.name
                    ?.trim()
                    ?.takeIf {
                        it.isNotBlank() &&
                            !it.startsWith("Unknown", ignoreCase = true) &&
                            !it.equals(callerId.operatorOrRegion.trim(), ignoreCase = true)
                    }
                val resolvedName = meaningfulContactName ?: meaningfulProfileName
                val headlineText = resolvedName ?: cleanNumber
                val avatarText = when {
                    resolvedName != null -> resolvedName.take(2).uppercase()
                    cleanNumber.any { it.isDigit() } -> cleanNumber.filter { it.isDigit() }.takeLast(2)
                    else -> "#"
                }

                val ringAccent = if (isSpamCall) CrimsonRecord else TealPulse
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(100.dp)
                        .scale(if (state.stage == ActiveCallStage.RINGING_INCOMING) ringScale else 1f)
                        .clip(CircleShape)
                        .background(ringAccent.copy(alpha = 0.16f))
                ) {
                    Text(
                        text = avatarText,
                        style = MaterialTheme.typography.displaySmall,
                        color = ringAccent
                    )
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = headlineText,
                    style = MaterialTheme.typography.headlineMedium,
                    fontFamily = if (resolvedName == null) JetBrainsMonoFamily else null,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 2
                )
                Spacer(Modifier.height(4.dp))
                val subtitleText = buildString {
                    if (resolvedName != null && resolvedName != cleanNumber) {
                        append(cleanNumber)
                    } else {
                        append("Unknown Number")
                    }
                    val op = callerId?.operatorOrRegion.orEmpty()
                    if (op.isNotBlank()) append(" · $op")
                }
                Text(
                    text = subtitleText,
                    fontFamily = JetBrainsMonoFamily,
                    color = Color(0xFFD8E6F3),
                    fontSize = 15.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )

                if (callerId != null) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = (if (isSpamCall) CrimsonRecord else if (isVerifiedCall) EmeraldRegistered else Color(0xFF3B82F6)).copy(alpha = 0.16f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = if (isSpamCall) {
                                "⚠ ${callerId.category.label} · ${callerId.spamReportsCount} community reports"
                            } else {
                                "Caller ID: ${callerId.category.label}"
                            },
                            color = if (isSpamCall) CrimsonRecord else if (isVerifiedCall) EmeraldRegistered else Color(0xFF93C5FD),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }

                if (!state.stickyNote.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = AmberSim2.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, AmberSim2.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = "Note: ${state.stickyNote}",
                            color = AmberSim2,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                val statusText = when (state.stage) {
                    ActiveCallStage.DIALING -> "Calling..."
                    ActiveCallStage.RINGING_INCOMING -> "Incoming Call"
                    ActiveCallStage.HOLDING -> "On Hold · ${formatCallTimer(state.elapsedSeconds)}"
                    ActiveCallStage.ACTIVE -> formatCallTimer(state.elapsedSeconds)
                    else -> "Ending..."
                }
                Text(
                    text = statusText,
                    fontFamily = JetBrainsMonoFamily,
                    color = if (state.stage == ActiveCallStage.ACTIVE) TealPulse else Color(0xFFCBD5E1),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium
                )

                if (state.isRecording || !recordingStatusNote.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = (if (state.isRecording) CrimsonRecord else TealPulse).copy(alpha = 0.18f),
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.FiberManualRecord,
                                contentDescription = "Recording status",
                                tint = if (state.isRecording) CrimsonRecord else TealPulse,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (state.isRecording) {
                                    "REC ${formatCallTimer(state.recordingSeconds)}"
                                } else {
                                    recordingStatusNote.orEmpty()
                                },
                                fontFamily = JetBrainsMonoFamily,
                                color = if (state.isRecording) CrimsonRecord else Color(0xFFE2E8F0),
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                if (state.hasSecondaryCall && !state.secondaryCallerLabel.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = AmberSim2.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, AmberSim2.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = state.secondaryCallerLabel,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (state.isSecondaryRinging) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = EmeraldRegistered,
                                        modifier = Modifier.clickable(onClick = onAnswerWaiting).testTag("incall_answer_waiting_btn")
                                    ) {
                                        Text(
                                            "Hold & Answer",
                                            color = Color.Black,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = CrimsonRecord,
                                        modifier = Modifier.clickable(onClick = onDeclineWaiting).testTag("incall_decline_waiting_btn")
                                    ) {
                                        Text(
                                            "Decline",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = TealPulse,
                                        modifier = Modifier.clickable(onClick = onSwapCalls).testTag("incall_swap_calls_btn")
                                    ) {
                                        Text(
                                            "Swap Calls",
                                            color = Color.Black,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                    if (state.canMergeCalls) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = Color.White.copy(alpha = 0.2f),
                                            modifier = Modifier.clickable(onClick = onMergeCalls).testTag("incall_merge_calls_btn")
                                        ) {
                                            Text(
                                                "Merge",
                                                color = Color.White,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Optional In-Call DTMF Keypad
            AnimatedVisibility(visible = showDtmf) {
                val keys = listOf(
                    listOf('1', '2', '3'),
                    listOf('4', '5', '6'),
                    listOf('7', '8', '9'),
                    listOf('*', '0', '#')
                )
                Surface(
                    color = Color(0xFF101C2B),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        keys.forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                row.forEach { ch ->
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF1A2B3F))
                                            .clickable { onSendDtmf(ch) }
                                            .testTag("dtmf_key_$ch")
                                    ) {
                                        Text(
                                            text = ch.toString(),
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 20.sp,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Controls + Hangup / Answer
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                if (state.stage != ActiveCallStage.RINGING_INCOMING) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            InCallActionTile(
                                icon = if (state.isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                                label = if (state.isMuted) "Unmute" else "Mute",
                                active = state.isMuted,
                                tag = "incall_mute_btn",
                                onClick = onToggleMute
                            )
                            InCallActionTile(
                                icon = Icons.AutoMirrored.Filled.VolumeUp,
                                label = "Speaker",
                                active = state.audioRoute == AudioRoute.SPEAKER,
                                tag = "incall_speaker_btn",
                                onClick = onToggleSpeaker
                            )
                            InCallActionTile(
                                icon = Icons.Default.BluetoothAudio,
                                label = "Bluetooth",
                                active = state.audioRoute == AudioRoute.BLUETOOTH,
                                tag = "incall_bluetooth_btn",
                                onClick = onToggleBluetooth
                            )
                            InCallActionTile(
                                icon = Icons.Default.Dialpad,
                                label = "Keypad",
                                active = showDtmf,
                                tag = "incall_keypad_btn",
                                onClick = { showDtmf = !showDtmf }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            InCallActionTile(
                                icon = if (state.isHold) Icons.Default.PlayArrow else Icons.Default.Pause,
                                label = if (state.isHold) "Resume" else "Hold",
                                active = state.isHold,
                                tag = "incall_hold_btn",
                                onClick = onToggleHold
                            )
                            InCallActionTile(
                                icon = Icons.Default.FiberManualRecord,
                                label = if (state.isRecording) "Stop Rec" else "Record",
                                active = state.isRecording,
                                activeTint = CrimsonRecord,
                                tag = "incall_record_btn",
                                onClick = onToggleRecord
                            )
                            InCallActionTile(
                                icon = Icons.Default.CallEnd,
                                label = if (isSpamCall) "Spam ✓" else "Mark Spam",
                                active = isSpamCall,
                                activeTint = CrimsonRecord,
                                tag = "incall_report_spam_btn",
                                onClick = onReportSpam
                            )
                        }
                    }
                }

                if (state.stage == ActiveCallStage.RINGING_INCOMING) {
                    val quickReplies = listOf(
                        "ব্যস্ত আছি, পরে কল করছি",
                        "মিটিংয়ে আছি, SMS করুন",
                        "রাস্তায় আছি, একটু পর কল করছি"
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        quickReplies.forEach { reply ->
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = TealPulse.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, TealPulse.copy(alpha = 0.45f)),
                                modifier = Modifier.clickable { onDeclineWithQuickReply(reply) }
                            ) {
                                Text(
                                    text = "💬 $reply",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.stage == ActiveCallStage.RINGING_INCOMING) {
                        FilledIconButton(
                            onClick = onHangup,
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = CrimsonRecord),
                            modifier = Modifier
                                .size(72.dp)
                                .testTag("incall_decline_btn")
                        ) {
                            Icon(Icons.Default.CallEnd, contentDescription = "Decline call", tint = Color.White, modifier = Modifier.size(32.dp))
                        }

                        FilledIconButton(
                            onClick = onAnswer,
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = EmeraldRegistered),
                            modifier = Modifier
                                .size(72.dp)
                                .testTag("incall_answer_btn")
                        ) {
                            Icon(Icons.Default.Call, contentDescription = "Answer call", tint = Color.White, modifier = Modifier.size(32.dp))
                        }
                    } else {
                        FilledIconButton(
                            onClick = onHangup,
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = CrimsonRecord),
                            modifier = Modifier
                                .size(72.dp)
                                .testTag("incall_hangup_btn")
                        ) {
                            Icon(Icons.Default.CallEnd, contentDescription = "End call", tint = Color.White, modifier = Modifier.size(32.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InCallActionTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeTint: Color = TealPulse,
    tag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(8.dp)
            .testTag(tag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(if (active) activeTint.copy(alpha = 0.25f) else Color(0xFF172638))
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) activeTint else Color.White,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            color = if (active) activeTint else Color(0xFFB7C7D8),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

private fun formatCallTimer(seconds: Long): String {
    val mins = seconds / 60
    val secs = seconds % 60
    return "%02d:%02d".format(mins, secs)
}
