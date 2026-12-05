package com.example.presentation.vault

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.VaultRecording
import com.example.ui.theme.CrimsonRecord
import com.example.ui.theme.EmeraldRegistered
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.TealPulse
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun VaultScreen(
    viewModel: VaultViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var editingRec by remember { mutableStateOf<VaultRecording?>(null) }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.toggleVoiceMemo()
    }

    if (!state.isUnlocked) {
        VaultLockGate(
            hasPinConfigured = state.hasPinConfigured,
            biometricEnabled = state.biometricEnabled,
            pinError = state.pinError,
            onSetupPin = { viewModel.setupPin(it) },
            onVerifyPin = { viewModel.verifyPin(it) },
            onBiometricRequest = {
                val activity = context as? FragmentActivity
                if (activity != null) {
                    launchBiometricPrompt(
                        activity = activity,
                        onSuccess = { viewModel.unlockWithBiometric() },
                        onUnavailable = { msg -> viewModel.reportBiometricUnavailable(msg) }
                    )
                }
            }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp)
    ) {
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(TealPulse.copy(alpha = 0.16f))
                ) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = TealPulse, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text("Encrypted Vault", style = MaterialTheme.typography.titleLarge)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                            android.content.pm.PackageManager.PERMISSION_GRANTED
                        ) {
                            viewModel.toggleVoiceMemo()
                        } else {
                            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.isRecordingMemo) CrimsonRecord else TealPulse
                    ),
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("vault_voice_record_btn")
                ) {
                    Icon(
                        imageVector = if (state.isRecordingMemo) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = "Record Voice",
                        tint = if (state.isRecordingMemo) Color.White else Color.Black,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (state.isRecordingMemo) "Stop" else "Record",
                        color = if (state.isRecordingMemo) Color.White else Color.Black,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = { viewModel.lockVault() },
                    shape = CircleShape,
                    modifier = Modifier.testTag("lock_vault_btn")
                ) {
                    Icon(Icons.Default.Lock, contentDescription = "Lock vault", modifier = Modifier.size(16.dp))
                }
            }
        }

        AnimatedVisibility(visible = state.isRecordingMemo) {
            Surface(
                color = CrimsonRecord.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, CrimsonRecord.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.FiberManualRecord,
                        contentDescription = null,
                        tint = CrimsonRecord,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "REC %02d:%02d".format(state.recordingElapsedSec / 60, state.recordingElapsedSec % 60),
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        color = CrimsonRecord
                    )
                    Spacer(Modifier.width(12.dp))
                    val smoothAmp by animateFloatAsState(
                        targetValue = state.liveAmplitude.coerceIn(0.08f, 1f),
                        animationSpec = tween(durationMillis = 110),
                        label = "vault_live_amp"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(smoothAmp)
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(Brush.horizontalGradient(listOf(TealPulse, CrimsonRecord)))
                        )
                    }
                }
            }
        }

        state.statusMessage?.let { msg ->
            Spacer(Modifier.height(8.dp))
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(msg, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { viewModel.dismissStatus() }) { Text("OK") }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = { viewModel.setSearchQuery(it) },
            placeholder = { Text("Search number, tag, or notes...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().testTag("vault_search_input")
        )

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VaultFilter.entries.forEach { filter ->
                FilterChip(
                    selected = state.activeFilter == filter,
                    onClick = { viewModel.setFilter(filter) },
                    label = { Text(filter.name.replace("_", " ")) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        if (state.recordings.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.LockOpen, contentDescription = null, modifier = Modifier.size(48.dp), tint = TealPulse)
                Spacer(Modifier.height(8.dp))
                Text("Vault is empty", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Tap Record above or record calls during SIM/SIP calls",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.recordings, key = { it.id }) { rec ->
                    val isCurrent = state.playingRecordingId == rec.id
                    VaultRecordingCard(
                        recording = rec,
                        isPlaying = isCurrent && state.isPlaying,
                        isCurrent = isCurrent,
                        progress = if (isCurrent) state.playbackProgress else 0f,
                        speed = state.playbackSpeed,
                        onPlayToggle = { viewModel.togglePlayRecording(rec) },
                        onCycleSpeed = { viewModel.cyclePlaybackSpeed() },
                        onSeek = { viewModel.seekTo(it) },
                        onEditNotes = { editingRec = rec },
                        onShare = { viewModel.shareRecording(context, rec) },
                        onDelete = { viewModel.deleteRecording(rec) },
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }
    }

    editingRec?.let { rec ->
        var notes by remember(rec.id) { mutableStateOf(rec.notes) }
        var tags by remember(rec.id) { mutableStateOf(rec.tags.joinToString(", ")) }
        AlertDialog(
            onDismissRequest = { editingRec = null },
            title = { Text("Caller Notes & Tags") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notes") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tags,
                        onValueChange = { tags = it },
                        label = { Text("Tags (comma separated)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.updateNotesAndTags(rec.id, notes, tags)
                    editingRec = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingRec = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun VaultLockGate(
    hasPinConfigured: Boolean,
    biometricEnabled: Boolean,
    pinError: String?,
    onSetupPin: (String) -> Unit,
    onVerifyPin: (String) -> Unit,
    onBiometricRequest: () -> Unit
) {
    var pin by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(TealPulse.copy(alpha = 0.25f), EmeraldRegistered.copy(alpha = 0.2f))))
        ) {
            Icon(Icons.Default.Lock, contentDescription = null, tint = TealPulse, modifier = Modifier.size(40.dp))
        }

        Spacer(Modifier.height(18.dp))

        Text(
            text = if (hasPinConfigured) "Unlock Recordings Vault" else "Create Vault Security PIN",
            style = MaterialTheme.typography.headlineMedium
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "AES-256-GCM encrypted calls & voice notes",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(22.dp))

        OutlinedTextField(
            value = pin,
            onValueChange = { if (it.length <= 8) pin = it },
            label = { Text(if (hasPinConfigured) "Enter Vault PIN" else "Set 4–8 digit PIN") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            isError = pinError != null,
            supportingText = pinError?.let { { Text(it) } },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().testTag("vault_pin_input")
        )

        Spacer(Modifier.height(14.dp))

        Button(
            onClick = {
                if (hasPinConfigured) onVerifyPin(pin) else onSetupPin(pin)
            },
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("vault_pin_submit_btn")
        ) {
            Text(if (hasPinConfigured) "Unlock Vault" else "Save PIN & Unlock")
        }

        if (hasPinConfigured && biometricEnabled) {
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = onBiometricRequest,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("vault_biometric_btn")
            ) {
                Icon(Icons.Default.Fingerprint, contentDescription = "Biometric unlock")
                Spacer(Modifier.width(8.dp))
                Text("Unlock with Biometrics")
            }
        }
    }
}

@Composable
private fun VaultRecordingCard(
    recording: VaultRecording,
    isPlaying: Boolean,
    isCurrent: Boolean,
    progress: Float,
    speed: Float,
    onPlayToggle: () -> Unit,
    onCycleSpeed: () -> Unit,
    onSeek: (Float) -> Unit,
    onEditNotes: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dateLabel = remember(recording.timestampMillis) {
        SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()).format(Date(recording.timestampMillis))
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(
            1.dp,
            if (isCurrent) TealPulse.copy(alpha = 0.65f) else TealPulse.copy(alpha = 0.25f)
        ),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(TealPulse.copy(alpha = 0.25f), EmeraldRegistered.copy(alpha = 0.2f))))
                        .clickable(onClick = onPlayToggle)
                        .testTag("vault_play_btn_${recording.id}")
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = TealPulse
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = recording.contactName ?: recording.phoneNumber,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "${recording.carrierOrAccountLabel} · $dateLabel · ${recording.durationSeconds}s",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .clickable(onClick = onCycleSpeed)
                        .testTag("vault_speed_btn_${recording.id}")
                ) {
                    Text(
                        text = "${speed}x",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            val peaks = recording.waveformPeaks.ifEmpty { List(28) { 0.35f } }
            val activeColor = TealPulse
            val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
            ) {
                val barWidth = (size.width / (peaks.size * 1.6f)).coerceAtLeast(3f)
                val gap = (size.width - barWidth * peaks.size) / (peaks.size - 1).coerceAtLeast(1)
                peaks.forEachIndexed { idx, amp ->
                    val ratio = idx.toFloat() / peaks.size.coerceAtLeast(1)
                    val barH = (size.height * amp.coerceIn(0.12f, 1f))
                    val x = idx * (barWidth + gap)
                    val y = (size.height - barH) / 2f
                    drawRoundRect(
                        color = if (ratio <= progress && isCurrent) activeColor else inactiveColor,
                        topLeft = Offset(x, y),
                        size = Size(barWidth, barH),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                }
            }

            if (isCurrent) {
                Slider(
                    value = progress,
                    onValueChange = onSeek,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (recording.notes.isNotBlank() || recording.tags.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = buildString {
                        if (recording.tags.isNotEmpty()) append(recording.tags.joinToString(" · ") { "#$it" })
                        if (recording.notes.isNotBlank()) {
                            if (isNotEmpty()) append(" — ")
                            append(recording.notes)
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                IconButton(onClick = onEditNotes) {
                    Icon(Icons.Default.EditNote, contentDescription = "Edit notes & tags")
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Default.Share, contentDescription = "Share recording")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete recording", tint = CrimsonRecord)
                }
            }
        }
    }
}

private fun launchBiometricPrompt(
    activity: FragmentActivity,
    onSuccess: () -> Unit,
    onUnavailable: (String) -> Unit
) {
    val manager = BiometricManager.from(activity)
    val canAuth = manager.canAuthenticate(
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
    )
    if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
        onUnavailable("Biometric / device lock unavailable on this device. Please enter your PIN.")
        return
    }

    val executor = ContextCompat.getMainExecutor(activity)
    val prompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                    errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                ) {
                    onUnavailable(errString.toString().ifBlank { "Biometric error. Please use your PIN." })
                }
            }
        }
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle("Unlock Nihad Caller Vault")
        .setSubtitle("Authenticate to access encrypted call recordings")
        .setAllowedAuthenticators(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
        .build()
    prompt.authenticate(info)
}
