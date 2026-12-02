package com.example.presentation.settings

import android.app.Activity
import android.app.role.RoleManager
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsVoice
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.data.remote.GoogleDriveBackupService
import com.example.domain.model.AppThemeMode
import com.example.domain.model.BackupFrequency
import com.example.domain.model.CallTransport
import com.example.domain.model.RecordingRule
import com.example.domain.model.SipAccount
import com.example.domain.model.SipRegistrationStatus
import com.example.domain.model.SipTransport
import com.example.domain.model.UpdateCheckState
import com.example.presentation.sip.AMARIP_DEFAULT_HOST
import com.example.presentation.sip.AmarIpSipLoginDialog
import com.example.presentation.sip.AmarIpWebPortalDialog
import com.example.ui.theme.AmberSim2
import com.example.ui.theme.CobaltSignal
import com.example.ui.theme.CrimsonRecord
import com.example.ui.theme.EmeraldRegistered
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.TealPulse
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    onRequestRole: (String) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()

    var editingSip by remember { mutableStateOf<SipAccount?>(null) }
    var showAddSip by remember { mutableStateOf(false) }
    var showAmarIpLogin by remember { mutableStateOf(false) }
    var showAmarIpPortal by remember { mutableStateOf(false) }
    var showAddRule by remember { mutableStateOf(false) }
    var pendingDriveRestore by remember { mutableStateOf(false) }
    var remoteUrlDraft by remember(state.settings.remoteUpdateUrl) {
        mutableStateOf(state.settings.remoteUpdateUrl)
    }

    val existingAmarIp = state.sipAccounts.firstOrNull {
        it.domain.contains(AMARIP_DEFAULT_HOST, ignoreCase = true) ||
            it.displayName.contains("AmarIP", ignoreCase = true)
    }

    val driveAuthLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            runCatching {
                val authRes = Identity.getAuthorizationClient(context)
                    .getAuthorizationResultFromIntent(result.data)
                authRes.accessToken?.let { token ->
                    if (pendingDriveRestore) {
                        viewModel.triggerManualRestore(token)
                    } else {
                        viewModel.triggerManualBackup(token)
                    }
                }
            }
        }
    }

    val launchDriveAuthorizedAction: (Boolean) -> Unit = { isRestore ->
        pendingDriveRestore = isRestore
        val authReq = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(GoogleDriveBackupService.DRIVE_FILE_SCOPE)))
            .build()
        Identity.getAuthorizationClient(context)
            .authorize(authReq)
            .addOnSuccessListener { res ->
                val pi = res.pendingIntent
                if (res.hasResolution() && pi != null) {
                    driveAuthLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                } else {
                    if (isRestore) viewModel.triggerManualRestore(res.accessToken)
                    else viewModel.triggerManualBackup(res.accessToken)
                }
            }
            .addOnFailureListener {
                if (isRestore) viewModel.triggerManualRestore(null)
                else viewModel.triggerManualBackup(null)
            }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Default Phone & SMS Roles
        item {
            SettingsCard(title = "System Phone & SMS Roles", icon = Icons.Default.PhoneAndroid) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onRequestRole(RoleManager.ROLE_DIALER) },
                        enabled = !state.isDefaultDialer,
                        modifier = Modifier.weight(1f).testTag("settings_role_dialer_btn")
                    ) {
                        Text(if (state.isDefaultDialer) "Default Dialer ✓" else "Set Dialer")
                    }
                    OutlinedButton(
                        onClick = { onRequestRole(RoleManager.ROLE_SMS) },
                        enabled = !state.isDefaultSms,
                        modifier = Modifier.weight(1f).testTag("settings_role_sms_btn")
                    ) {
                        Text(if (state.isDefaultSms) "Default SMS ✓" else "Set SMS App")
                    }
                }
            }
        }

        // 1b. AmarIP (https://amarip.net/) Direct SIP Login & Web Portal Card
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(TealPulse, EmeraldRegistered)))
                        ) {
                            Icon(Icons.Default.PhoneInTalk, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("AmarIP VoIP Account", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "https://amarip.net/ · SIP Calling",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.bodySmall,
                                color = TealPulse
                            )
                        }
                        if (existingAmarIp != null) {
                            Surface(
                                shape = CircleShape,
                                color = EmeraldRegistered.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = existingAmarIp.registrationStatus.name,
                                    color = EmeraldRegistered,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = existingAmarIp?.let {
                            "Logged in as ${it.username}@${it.domain} (${it.statusDetail.ifBlank { it.registrationStatus.name }})"
                        } ?: "Log in with your amarip.net SIP account or open the AmarIP web portal to manage balance & numbers.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { showAmarIpLogin = true },
                            colors = ButtonDefaults.buttonColors(containerColor = TealPulse),
                            shape = CircleShape,
                            modifier = Modifier.weight(1f).testTag("settings_amarip_login_btn")
                        ) {
                            Text(
                                text = if (existingAmarIp == null) "AmarIP SIP Login" else "Update Login",
                                color = Color.Black,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedButton(
                            onClick = { showAmarIpPortal = true },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f).testTag("settings_amarip_portal_btn")
                        ) {
                            Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Web Portal")
                        }
                    }
                }
            }
        }

        // 2. Multi-Account SIP / VoIP Manager
        item {
            SettingsCard(
                title = "Multi-Account SIP & Balance",
                icon = Icons.Default.SettingsVoice,
                trailing = {
                    Row {
                        IconButton(onClick = { viewModel.refreshAllBalances() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh balances")
                        }
                        IconButton(
                            onClick = { showAddSip = true },
                            modifier = Modifier.testTag("add_sip_account_btn")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Add SIP Account")
                        }
                    }
                }
            ) {
                if (state.sipAccounts.isEmpty()) {
                    Text(
                        "No SIP accounts configured. Tap + to add UDP/TCP/TLS VoIP accounts.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.sipAccounts.forEach { acc ->
                            val regColor = when (acc.registrationStatus) {
                                SipRegistrationStatus.REGISTERED -> EmeraldRegistered
                                SipRegistrationStatus.CONNECTING -> AmberSim2
                                SipRegistrationStatus.FAILED -> CrimsonRecord
                                SipRegistrationStatus.DISABLED -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(regColor)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${acc.displayName} (${acc.transport.name}:${acc.port})", fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "${acc.username}@${acc.domain} · ${acc.registrationStatus.name}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        acc.balance?.let { bal ->
                                            Text(
                                                "Balance: ${bal.amountText} (${bal.source})",
                                                fontFamily = JetBrainsMonoFamily,
                                                color = if (bal.isLowBalance) AmberSim2 else TealPulse,
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                        }
                                    }
                                    Switch(
                                        checked = acc.enabled,
                                        onCheckedChange = { viewModel.toggleSipAccount(acc, it) }
                                    )
                                    IconButton(onClick = { editingSip = acc }) {
                                        Icon(Icons.Default.Edit, contentDescription = "Edit SIP")
                                    }
                                    IconButton(onClick = { viewModel.deleteSipAccount(acc.id) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete SIP", tint = CrimsonRecord)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Prefix Auto-Routing Rules
        item {
            SettingsCard(
                title = "Prefix Auto-Routing Rules",
                icon = Icons.Default.Route,
                trailing = {
                    IconButton(onClick = { showAddRule = true }, modifier = Modifier.testTag("add_routing_rule_btn")) {
                        Icon(Icons.Default.Add, contentDescription = "Add rule")
                    }
                }
            ) {
                if (state.routingRules.isEmpty()) {
                    Text(
                        "Route prefixes (e.g. +44 -> SIP) automatically when dialing.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    state.routingRules.forEach { rule ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${rule.prefix}* → ${rule.targetTransport.name} ${rule.label}", fontFamily = JetBrainsMonoFamily)
                            IconButton(onClick = { viewModel.deleteRoutingRule(rule.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete rule")
                            }
                        }
                    }
                }
            }
        }

        // 4. Smart Call Recording & Vault Security
        item {
            SettingsCard(title = "Auto Call Recording & Vault", icon = Icons.Default.Security) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Enable Auto Call Recording")
                    Switch(
                        checked = state.settings.autoRecordEnabled,
                        onCheckedChange = { viewModel.setRecordingConfig(it, state.settings.recordingRule) },
                        modifier = Modifier.testTag("auto_record_switch")
                    )
                }
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    RecordingRule.entries.forEach { rule ->
                        FilterChip(
                            selected = state.settings.recordingRule == rule,
                            onClick = { viewModel.setRecordingConfig(state.settings.autoRecordEnabled, rule) },
                            label = { Text(rule.name.replace("_", " ")) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Biometric Unlock for Vault")
                    Switch(
                        checked = state.settings.biometricVaultEnabled,
                        onCheckedChange = { viewModel.setBiometricVault(it) }
                    )
                }
            }
        }

        // 5. Adaptive Theme Switcher (System / Light / Dark / AMOLED Black)
        item {
            SettingsCard(title = "Appearance & AMOLED Theme", icon = Icons.Default.Palette) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AppThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.settings.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            label = {
                                Text(
                                    when (mode) {
                                        AppThemeMode.SYSTEM -> "System"
                                        AppThemeMode.LIGHT -> "Light"
                                        AppThemeMode.DARK -> "Dark"
                                        AppThemeMode.AMOLED_BLACK -> "AMOLED"
                                    }
                                )
                            },
                            modifier = Modifier.testTag("theme_chip_${mode.name}")
                        )
                    }
                }
            }
        }

        // 6. Automated Google Drive Backup & Restore
        item {
            SettingsCard(title = "Google Drive Backup & Restore", icon = Icons.Default.CloudUpload) {
                Text(
                    text = state.backupState.signedInEmail?.let { "Signed in: $it" }
                        ?: "Sign in with Google to back up logs, messages, encrypted SIP configs & Vault recordings to 'Nihad Caller Backups'.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                state.settings.lastBackupMillis?.let { ts ->
                    Text(
                        text = "Last backup: ${DateUtils.getRelativeTimeSpanString(ts)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = TealPulse
                    )
                }

                if (state.backupState.isRunning) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { state.backupState.progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(state.backupState.statusMessage, style = MaterialTheme.typography.bodyMedium)
                } else if (state.backupState.errorMessage != null) {
                    Text(
                        state.backupState.errorMessage ?: "",
                        color = CrimsonRecord,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (activity != null) {
                                scope.launch {
                                    runCatching {
                                        val cm = CredentialManager.create(activity)
                                        val option = GetSignInWithGoogleOption.Builder(
                                            activity.packageName
                                        ).build()
                                        val req = GetCredentialRequest.Builder()
                                            .addCredentialOption(option)
                                            .build()
                                        val resp = cm.getCredential(activity, req)
                                        val cred = GoogleIdTokenCredential.createFrom(resp.credential.data)
                                        viewModel.onGoogleSignedIn(cred.id)
                                    }
                                }
                            }
                        },
                        modifier = Modifier.testTag("drive_google_signin_btn")
                    ) {
                        Icon(Icons.Default.CloudDone, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Google Sign-In")
                    }

                    Button(
                        onClick = { launchDriveAuthorizedAction(false) },
                        modifier = Modifier.testTag("drive_backup_now_btn")
                    ) {
                        Text("Backup Now")
                    }

                    OutlinedButton(
                        onClick = { launchDriveAuthorizedAction(true) },
                        modifier = Modifier.testTag("drive_restore_btn")
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Restore")
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text("Scheduled Auto-Backup (WorkManager):", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BackupFrequency.entries.forEach { freq ->
                        FilterChip(
                            selected = state.settings.backupFrequency == freq,
                            onClick = { viewModel.setBackupFrequency(freq) },
                            label = { Text(freq.name.replace("_", " ")) }
                        )
                    }
                }
            }
        }

        // 7. Dual In-App Update System (Google Play + Remote JSON APK)
        item {
            SettingsCard(title = "Dual In-App Update System", icon = Icons.Default.SystemUpdate) {
                Text(
                    "Installed Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = remoteUrlDraft,
                    onValueChange = { remoteUrlDraft = it },
                    label = { Text("Remote version.json URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("remote_update_url_input")
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { viewModel.checkPlayUpdate() },
                        modifier = Modifier.weight(1f).testTag("check_play_update_btn")
                    ) { Text("Play Store Check") }

                    Button(
                        onClick = {
                            viewModel.updateRemoteManifestUrl(remoteUrlDraft)
                            viewModel.checkRemoteUpdate(remoteUrlDraft)
                        },
                        modifier = Modifier.weight(1f).testTag("check_remote_update_btn")
                    ) { Text("Remote JSON Check") }
                }

                when (val upd = state.updateState) {
                    is UpdateCheckState.Checking -> {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    is UpdateCheckState.Downloading -> {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { upd.progressPercent / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Downloading ${upd.title}: ${upd.progressPercent}%")
                    }
                    is UpdateCheckState.PlayUpdateAvailable -> {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { activity?.let { viewModel.startPlayUpdate(it, immediate = false) } }) {
                                Text("Flexible Update")
                            }
                            OutlinedButton(onClick = { activity?.let { viewModel.startPlayUpdate(it, immediate = true) } }) {
                                Text("Immediate")
                            }
                        }
                    }
                    is UpdateCheckState.ReadyToInstall -> {
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { viewModel.completePlayUpdate() }) {
                            Icon(Icons.Default.Download, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Complete Play Update (${upd.fileName})")
                        }
                    }
                    is UpdateCheckState.UpToDate -> {
                        Text("You are on the latest version.", color = EmeraldRegistered)
                    }
                    is UpdateCheckState.Error -> {
                        Text(upd.message, color = CrimsonRecord, style = MaterialTheme.typography.bodyMedium)
                    }
                    is UpdateCheckState.RemoteUpdateAvailable, UpdateCheckState.Idle -> Unit
                }
            }
        }
    }

    // Remote Update "What's New" Dialog
    val remoteAvailable = state.updateState as? UpdateCheckState.RemoteUpdateAvailable
    if (remoteAvailable != null) {
        val m = remoteAvailable.manifest
        AlertDialog(
            onDismissRequest = { viewModel.dismissUpdateState() },
            title = { Text("Update Available: v${m.versionName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("What's New:", fontWeight = FontWeight.Bold)
                    Text(m.releaseNotes)
                    Text("SHA-256: ${m.sha256.take(16)}...", fontFamily = JetBrainsMonoFamily)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    activity?.let { viewModel.openRemoteRelease(it, m) }
                }) { Text("Open Release") }
            },
            dismissButton = {
                if (!m.mandatory) {
                    TextButton(onClick = { viewModel.dismissUpdateState() }) { Text("Later") }
                }
            }
        )
    }

    // Add / Edit SIP Account Dialog
    if (showAddSip || editingSip != null) {
        SipAccountEditorDialog(
            existing = editingSip,
            initialPassword = editingSip?.let { viewModel.getSipPassword(it.id) } ?: "",
            onDismiss = {
                showAddSip = false
                editingSip = null
            },
            onSave = { name, user, pass, domain, port, transport, enabled, balUrl, threshold ->
                viewModel.saveSipAccount(
                    id = editingSip?.id ?: 0L,
                    displayName = name,
                    username = user,
                    password = pass,
                    domain = domain,
                    port = port,
                    transport = transport,
                    enabled = enabled,
                    balanceApiUrl = balUrl,
                    lowBalanceThreshold = threshold
                )
                showAddSip = false
                editingSip = null
            }
        )
    }

    if (showAddRule) {
        var prefix by remember { mutableStateOf("+44") }
        var label by remember { mutableStateOf("UK VoIP") }
        var target by remember { mutableStateOf(CallTransport.SIP) }
        AlertDialog(
            onDismissRequest = { showAddRule = false },
            title = { Text("New Auto-Routing Rule") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = prefix, onValueChange = { prefix = it }, label = { Text("Dialed Prefix") })
                    OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Rule Label") })
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CallTransport.entries.forEach { tr ->
                            FilterChip(selected = target == tr, onClick = { target = tr }, label = { Text(tr.name) })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.saveRoutingRule(prefix, target, state.sipAccounts.firstOrNull()?.id, label)
                    showAddRule = false
                }) { Text("Save Rule") }
            },
            dismissButton = { TextButton(onClick = { showAddRule = false }) { Text("Cancel") } }
        )
    }

    if (showAmarIpLogin) {
        AmarIpSipLoginDialog(
            existingAccount = existingAmarIp,
            initialPassword = existingAmarIp?.let { viewModel.getSipPassword(it.id) } ?: "",
            onDismiss = { showAmarIpLogin = false },
            onOpenWebPortal = {
                showAmarIpLogin = false
                showAmarIpPortal = true
            },
            onLoginAndConnect = { name, user, pass, domain, port, transport, balUrl, setDefault ->
                viewModel.saveSipAccount(
                    id = existingAmarIp?.id ?: 0L,
                    displayName = name,
                    username = user,
                    password = pass,
                    domain = domain,
                    port = port,
                    transport = transport,
                    enabled = true,
                    balanceApiUrl = balUrl,
                    lowBalanceThreshold = 2.0,
                    setAsDefaultRoute = setDefault
                )
                showAmarIpLogin = false
            }
        )
    }

    if (showAmarIpPortal) {
        AmarIpWebPortalDialog(
            onDismiss = { showAmarIpPortal = false },
            onProceedToSipSetup = {
                showAmarIpPortal = false
                showAmarIpLogin = true
            }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, contentDescription = null, tint = TealPulse)
                    Spacer(Modifier.width(8.dp))
                    Text(title, style = MaterialTheme.typography.titleMedium)
                }
                trailing?.invoke()
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SipAccountEditorDialog(
    existing: SipAccount?,
    initialPassword: String,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, Int, SipTransport, Boolean, String, Double) -> Unit
) {
    var displayName by remember { mutableStateOf(existing?.displayName ?: "") }
    var username by remember { mutableStateOf(existing?.username ?: "") }
    var password by remember { mutableStateOf(initialPassword) }
    var domain by remember { mutableStateOf(existing?.domain ?: "") }
    var port by remember { mutableStateOf((existing?.port ?: 5060).toString()) }
    var transport by remember { mutableStateOf(existing?.transport ?: SipTransport.UDP) }
    var balanceUrl by remember { mutableStateOf(existing?.balanceApiUrl ?: "") }
    var threshold by remember { mutableStateOf((existing?.lowBalanceThreshold ?: 2.0).toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add SIP Account" else "Edit SIP Account") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    OutlinedTextField(value = displayName, onValueChange = { displayName = it }, label = { Text("Display Name (e.g. Work VoIP)") })
                }
                item {
                    OutlinedTextField(value = domain, onValueChange = { domain = it }, label = { Text("SIP Server / Domain") })
                }
                item {
                    OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username") })
                }
                item {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation()
                    )
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = port,
                            onValueChange = { port = it },
                            label = { Text("Port") },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = threshold,
                            onValueChange = { threshold = it },
                            label = { Text("Low Alert $") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SipTransport.entries.forEach { t ->
                            FilterChip(selected = transport == t, onClick = { transport = t }, label = { Text(t.name) })
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        value = balanceUrl,
                        onValueChange = { balanceUrl = it },
                        label = { Text("Balance REST JSON URL (optional)") }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (displayName.isNotBlank() && domain.isNotBlank() && username.isNotBlank()) {
                    onSave(
                        displayName,
                        username,
                        password,
                        domain,
                        port.toIntOrNull() ?: 5060,
                        transport,
                        true,
                        balanceUrl,
                        threshold.toDoubleOrNull() ?: 2.0
                    )
                }
            }) { Text("Save & Register") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
