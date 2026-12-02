package com.example.presentation.call

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Hd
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by appPreferences.settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            val callState by orchestrator.activeCall.collectAsStateWithLifecycle()
            val recordingNote by orchestrator.recordingStatusNote.collectAsStateWithLifecycle()

            LaunchedEffect(callState) {
                if (callState == null) {
                    finish()
                }
            }

            NihadCallerTheme(themeMode = settings?.themeMode ?: AppThemeMode.DARK) {
                callState?.let { state ->
                    InCallScreen(
                        state = state,
                        recordingStatusNote = recordingNote,
                        onAnswer = { orchestrator.answerCall() },
                        onHangup = { orchestrator.endOrRejectCall() },
                        onToggleMute = { orchestrator.toggleMute() },
                        onToggleSpeaker = { orchestrator.toggleSpeaker() },
                        onToggleHold = { orchestrator.toggleHold() },
                        onToggleRecord = { orchestrator.toggleRecording() },
                        onSendDtmf = { orchestrator.sendDtmf(it) }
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
    onAnswer: () -> Unit,
    onHangup: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleHold: () -> Unit,
    onToggleRecord: () -> Unit,
    onSendDtmf: (Char) -> Unit
) {
    var showDtmf by remember { mutableStateOf(false) }
    val pulse = rememberInfiniteTransition(label = "call_pulse")
    val ringScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.14f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "ring_scale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF07131F),
                        Color(0xFF0C1D2E),
                        Color(0xFF050A10)
                    )
                )
            )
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                }

                Spacer(Modifier.height(28.dp))

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(104.dp)
                        .scale(if (state.stage == ActiveCallStage.RINGING_INCOMING) ringScale else 1f)
                        .clip(CircleShape)
                        .background(TealPulse.copy(alpha = 0.14f))
                ) {
                    Text(
                        text = (state.contactName ?: state.number).take(2).uppercase(),
                        style = MaterialTheme.typography.displaySmall,
                        color = TealPulse
                    )
                }

                Spacer(Modifier.height(18.dp))

                Text(
                    text = state.contactName ?: state.number,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White
                )
                if (state.contactName != null) {
                    Text(
                        text = state.number,
                        fontFamily = JetBrainsMonoFamily,
                        color = Color(0xFF9FB2C7),
                        fontSize = 15.sp
                    )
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
