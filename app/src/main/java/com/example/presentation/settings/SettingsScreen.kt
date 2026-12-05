package com.example.presentation.settings

import android.app.Activity
import android.app.role.RoleManager
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppThemeMode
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onRequestRole: (String) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? Activity

    var editingSip by remember { mutableStateOf<SipAccount?>(null) }
    var showAddSip by remember { mutableStateOf(false) }
    var showAmarIpLogin by remember { mutableStateOf(false) }
    var showAmarIpPortal by remember { mutableStateOf(false) }
    var showAddRule by remember { mutableStateOf(false) }
    var remoteUrlDraft by remember(state.settings.remoteUpdateUrl) {
        mutableStateOf(state.settings.remoteUpdateUrl)
    }
    var githubSlugDraft by remember(state.settings.githubRepoSlug) {
        mutableStateOf(state.settings.githubRepoSlug)
    }
    var autoReplyDraft by remember(state.settings.autoReplyMessage) {
        mutableStateOf(state.settings.autoReplyMessage)
    }
    var blockedPrefixesDraft by remember(state.settings.blockedPrefixesCsv) {
        mutableStateOf(state.settings.blockedPrefixesCsv)
    }
    var fakeCallCountdownMsg by remember { mutableStateOf<String?>(null) }

    val existingAmarIp = state.sipAccounts.firstOrNull {
        it.domain.contains(AMARIP_DEFAULT_HOST, ignoreCase = true) ||
            it.displayName.contains("AmarIP", ignoreCase = true)
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let { viewModel.exportLocalBackup(it) }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.importLocalBackup(it) }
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

        // 2. Unified AmarIP & Multi-Account SIP Manager
        item {
            SettingsCard(
                title = "AmarIP & SIP VoIP Accounts",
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
                            Icon(Icons.Default.Add, contentDescription = "Add Custom SIP Account")
                        }
                    }
                }
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { showAmarIpLogin = true },
                        colors = ButtonDefaults.buttonColors(containerColor = TealPulse),
                        shape = CircleShape,
                        modifier = Modifier.weight(1f).testTag("settings_amarip_login_btn")
                    ) {
                        Text(
                            text = if (existingAmarIp == null) "AmarIP SIP Login" else "Update AmarIP",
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
                        Text("AmarIP Portal")
                    }
                }

                Spacer(Modifier.height(10.dp))

                if (state.sipAccounts.isEmpty()) {
                    Text(
                        "No SIP accounts configured. Tap 'AmarIP SIP Login' or '+' to add any UDP/TCP/TLS VoIP account.",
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
                                        if (acc.statusDetail.isNotBlank()) {
                                            Text(
                                                text = acc.statusDetail,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = regColor
                                            )
                                        }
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
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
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
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Truecaller Auto-Block High-Risk Spam")
                    Switch(
                        checked = state.settings.autoBlockSpamEnabled,
                        onCheckedChange = { viewModel.setAutoBlockSpam(it) },
                        modifier = Modifier.testTag("auto_block_spam_switch")
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Block Unknown / Private Numbers", fontWeight = FontWeight.SemiBold)
                        Text(
                            "নম্বর লুকানো বা Private কল অটোমেটিক ব্লক করবে",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.settings.blockUnknownPrivateCalls,
                        onCheckedChange = { viewModel.setBlockUnknownPrivateCalls(it) },
                        modifier = Modifier.testTag("block_unknown_private_switch")
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = blockedPrefixesDraft,
                        onValueChange = { blockedPrefixesDraft = it },
                        label = { Text("Block Prefixes (e.g. +99, 140)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("blocked_prefixes_input")
                    )
                    Button(
                        onClick = { viewModel.setBlockedPrefixesCsv(blockedPrefixesDraft) },
                        colors = ButtonDefaults.buttonColors(containerColor = TealPulse),
                        modifier = Modifier.testTag("save_blocked_prefixes_btn")
                    ) {
                        Text("Save", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("DND Quiet Hours (Silence Non-Contacts)", fontWeight = FontWeight.SemiBold)
                        Text(
                            "নির্দিষ্ট সময়ে অপরিচিত কলের রিং সাইলেন্ট থাকবে (%02d:00–%02d:00)".format(
                                state.settings.dndStartHour,
                                state.settings.dndEndHour
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.settings.dndEnabled,
                        onCheckedChange = {
                            viewModel.setDndConfig(it, state.settings.dndStartHour, state.settings.dndEndHour)
                        },
                        modifier = Modifier.testTag("dnd_quiet_hours_switch")
                    )
                }
                if (state.settings.dndEnabled) {
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(
                            Triple(22, 6, "22:00–06:00"),
                            Triple(23, 7, "23:00–07:00"),
                            Triple(0, 8, "00:00–08:00")
                        ).forEach { (startH, endH, label) ->
                            FilterChip(
                                selected = state.settings.dndStartHour == startH && state.settings.dndEndHour == endH,
                                onClick = { viewModel.setDndConfig(true, startH, endH) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }
        }

        // 4b. Smart Call Alerts, Busy Auto-SMS Reply, AmarIP Prefix & Fake Call Test
        item {
            SettingsCard(title = "Smart Call Alerts, Auto-Reply & Tools", icon = Icons.Default.PhoneInTalk) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Caller Name Announcer (Voice TTS)", fontWeight = FontWeight.SemiBold)
                        Text(
                            "ইনকামিং কল এলে কলারের নাম বা নম্বর ভয়েসে বলে দেবে",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.settings.callerNameAnnouncerEnabled,
                        onCheckedChange = { viewModel.setCallerNameAnnouncer(it) },
                        modifier = Modifier.testTag("caller_announcer_switch")
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Flashlight Blink on Incoming Call", fontWeight = FontWeight.SemiBold)
                        Text(
                            "কল এলে ফোনের পেছনের ফ্ল্যাশ লাইট ব্লিংক করবে",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.settings.flashOnCallEnabled,
                        onCheckedChange = { viewModel.setFlashOnCall(it) },
                        modifier = Modifier.testTag("flash_on_call_switch")
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Flip Phone to Silence Call", fontWeight = FontWeight.SemiBold)
                        Text(
                            "ইনকামিং কল এলে ফোন উল্টে রাখলে রিং সাইলেন্ট হবে (শুধু রিংয়ের সময় সেন্সর চালু হয়)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.settings.flipToSilenceEnabled,
                        onCheckedChange = { viewModel.setFlipToSilenceEnabled(it) },
                        modifier = Modifier.testTag("flip_to_silence_switch")
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Busy Auto-SMS Reply on Declined Call", fontWeight = FontWeight.SemiBold)
                        Text(
                            "কল কেটে দিলে নিচের মেসেজ অটোমেটিক SMS চলে যাবে",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.settings.autoReplyBusyEnabled,
                        onCheckedChange = { viewModel.setAutoReplyBusy(it, autoReplyDraft) },
                        modifier = Modifier.testTag("auto_reply_busy_switch")
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = autoReplyDraft,
                        onValueChange = { autoReplyDraft = it },
                        label = { Text("Auto-Reply SMS Message") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("auto_reply_message_input")
                    )
                    Button(
                        onClick = { viewModel.setAutoReplyBusy(state.settings.autoReplyBusyEnabled, autoReplyDraft) },
                        colors = ButtonDefaults.buttonColors(containerColor = TealPulse),
                        modifier = Modifier.testTag("save_auto_reply_msg_btn")
                    ) {
                        Text("Save", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("AmarIP Smart Prefix (01... → 8801...)", fontWeight = FontWeight.SemiBold)
                        Text(
                            "AmarIP SIP কলে লোকাল 01XXXXXXXXX নম্বরে অটো 88 যোগ করবে",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.settings.amarIpAutoPrefix880,
                        onCheckedChange = { viewModel.setAmarIpAutoPrefix880(it) },
                        modifier = Modifier.testTag("amarip_prefix_880_switch")
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        viewModel.triggerQuickFakeCall()
                        fakeCallCountdownMsg = "Fake Call scheduled! 5 সেকেন্ড পর রিং বাজবে..."
                    },
                    modifier = Modifier.fillMaxWidth().testTag("settings_test_fake_call_btn")
                ) {
                    Icon(Icons.Default.PhoneInTalk, contentDescription = null, modifier = Modifier.size(16.dp), tint = TealPulse)
                    Spacer(Modifier.width(6.dp))
                    Text("Test Fake Incoming Call (5s Delay)", color = TealPulse, fontWeight = FontWeight.Bold)
                }
                fakeCallCountdownMsg?.let { msg ->
                    Spacer(Modifier.height(4.dp))
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = EmeraldRegistered)
                }
            }
        }

        // 5. Adaptive Theme & App Language Switcher
        item {
            SettingsCard(title = "Appearance, AMOLED & Language", icon = Icons.Default.Palette) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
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
                Spacer(Modifier.height(8.dp))
                Text(
                    "App Language / ভাষা",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = state.settings.appLanguage == lang,
                            onClick = { viewModel.setAppLanguage(lang) },
                            label = {
                                Text(if (lang == AppLanguage.EN) "English" else "বাংলা")
                            },
                            modifier = Modifier.testTag("language_chip_${lang.name}")
                        )
                    }
                }
            }
        }

        // 6. Local File Backup & Restore (Phone Storage or Google Drive via System Picker)
        item {
            SettingsCard(title = "Backup & Restore (JSON File)", icon = Icons.Default.CloudUpload) {
                Text(
                    text = "লগইন ছাড়াই আপনার Call Logs, Messages, SIP Accounts, Blocklist ও Sticky Notes একটি JSON ফাইলে ফোনে বা Google Drive-এ সেভ ও রিস্টোর করুন।",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                state.settings.lastBackupMillis?.let { ts ->
                    Spacer(Modifier.height(4.dp))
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
                    Spacer(Modifier.height(6.dp))
                    Text(
                        state.backupState.errorMessage ?: "",
                        color = CrimsonRecord,
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else if (state.backupState.statusMessage.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        state.backupState.statusMessage,
                        color = EmeraldRegistered,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            exportBackupLauncher.launch("nihad_caller_backup.json")
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TealPulse),
                        modifier = Modifier.weight(1f).testTag("local_backup_export_btn")
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.Black)
                        Spacer(Modifier.width(6.dp))
                        Text("Export Backup", color = Color.Black, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = {
                            importBackupLauncher.launch(arrayOf("application/json", "*/*"))
                        },
                        modifier = Modifier.weight(1f).testTag("local_backup_import_btn")
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Restore File")
                    }
                }
            }
        }

        // 7. GitHub In-App Auto-Update System
        item {
            SettingsCard(title = "In-App Auto-Update (GitHub)", icon = Icons.Default.SystemUpdate) {
                Text(
                    "Installed Version: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                    fontFamily = JetBrainsMonoFamily,
                    color = TealPulse,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "AI Studio থেকে GitHub-এ পুশ করলে এই Repo থেকে ফোনের অ্যাপ অটোমেটিক নতুন APK আপডেট চেক ও ডাউনলোড করবে।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Auto-Check Update When App Opens")
                    Switch(
                        checked = state.settings.autoCheckUpdatesOnLaunch,
                        onCheckedChange = { viewModel.setAutoCheckUpdatesOnLaunch(it) },
                        modifier = Modifier.testTag("auto_check_updates_switch")
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = githubSlugDraft,
                        onValueChange = { githubSlugDraft = it },
                        label = { Text("GitHub Repo (e.g. username/nihad-caller)") },
                        placeholder = { Text("username/repo") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("github_repo_slug_input")
                    )
                    Button(
                        onClick = { viewModel.setGithubAutoUpdateRepo(githubSlugDraft) },
                        colors = ButtonDefaults.buttonColors(containerColor = TealPulse),
                        modifier = Modifier.testTag("save_github_auto_update_btn")
                    ) {
                        Text("Connect", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = remoteUrlDraft,
                    onValueChange = { remoteUrlDraft = it },
                    label = { Text("Remote version.json URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("remote_update_url_input")
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        viewModel.updateRemoteManifestUrl(remoteUrlDraft)
                        viewModel.checkRemoteUpdate(remoteUrlDraft)
                    },
                    modifier = Modifier.fillMaxWidth().testTag("check_remote_update_btn")
                ) { Text("Check GitHub Update Now") }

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
                    is UpdateCheckState.UpToDate -> {
                        Spacer(Modifier.height(6.dp))
                        Text("✓ You are on the latest version (v${BuildConfig.VERSION_NAME}).", color = EmeraldRegistered)
                    }
                    is UpdateCheckState.ReadyToInstall -> {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "✓ Ready: ${upd.fileName}" + if (upd.verifiedSha256) " (SHA-256 verified)" else "",
                            color = EmeraldRegistered,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(6.dp))
                        Button(
                            onClick = { activity?.let { viewModel.installPendingApk(it) } },
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldRegistered),
                            modifier = Modifier.fillMaxWidth().testTag("install_downloaded_apk_btn")
                        ) {
                            Text("Install Downloaded APK", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                    is UpdateCheckState.Error -> {
                        Spacer(Modifier.height(6.dp))
                        Text(upd.message, color = CrimsonRecord, style = MaterialTheme.typography.bodyMedium)
                    }
                    is UpdateCheckState.RemoteUpdateAvailable,
                    UpdateCheckState.Idle -> Unit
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
                Button(onClick = {
                    activity?.let { viewModel.downloadAndInstallRemoteUpdate(it, m) }
                }) { Text("Download & Install") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        activity?.let { viewModel.openRemoteRelease(it, m) }
                    }) { Text("Browser") }
                    if (!m.mandatory) {
                        TextButton(onClick = { viewModel.dismissUpdateState() }) { Text("Later") }
                    }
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
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, TealPulse.copy(alpha = 0.25f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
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
