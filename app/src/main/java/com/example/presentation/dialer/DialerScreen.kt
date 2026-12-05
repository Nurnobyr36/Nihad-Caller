package com.example.presentation.dialer

import android.Manifest
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.ContactsContract
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.CallDirection
import com.example.domain.model.CallLogFilter
import com.example.domain.model.CallLogItem
import com.example.domain.model.CallTransport
import com.example.domain.model.SipAccount
import com.example.domain.model.SipRegistrationStatus
import com.example.presentation.sip.AMARIP_DEFAULT_HOST
import com.example.presentation.sip.AmarIpSipLoginDialog
import com.example.presentation.sip.AmarIpWebPortalDialog
import com.example.service.telecom.IncomingCallAlertHelper
import com.example.ui.theme.AmberSim2
import com.example.ui.theme.CobaltSignal
import com.example.ui.theme.CrimsonRecord
import com.example.ui.theme.EmeraldRegistered
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.TealPulse

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DialerScreen(
    onRequestDefaultDialer: (String) -> Unit,
    onOpenChat: (String) -> Unit = {},
    viewModel: DialerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var routeMenuExpanded by remember { mutableStateOf(false) }
    var showAmarIpLogin by remember { mutableStateOf(false) }
    var showAmarIpPortal by remember { mutableStateOf(false) }
    var showSmartTools by remember { mutableStateOf(false) }
    var taggingDialogNumber by remember { mutableStateOf<String?>(null) }

    val callLogPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.refreshDeviceData()
        }
    }

    val syncDeviceCallLogs: () -> Unit = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED) {
            viewModel.refreshDeviceData()
        } else {
            callLogPermLauncher.launch(Manifest.permission.READ_CALL_LOG)
        }
    }

    val activeSip = state.sipAccounts.firstOrNull { it.id == state.selectedSipAccountId }
        ?: state.sipAccounts.firstOrNull { it.enabled }
    val existingAmarIp = state.sipAccounts.firstOrNull {
        it.domain.contains(AMARIP_DEFAULT_HOST, ignoreCase = true) ||
            it.displayName.contains("AmarIP", ignoreCase = true)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp)
    ) {
        Spacer(Modifier.height(8.dp))

        // Top Bar: Dual SIM Badges + Live SIP Balance Checker
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            state.simSlots.forEach { sim ->
                val isSelected = (sim.slotIndex == 0 && state.selectedTransport == CallTransport.SIM_1) ||
                    (sim.slotIndex == 1 && state.selectedTransport == CallTransport.SIM_2)
                val badgeColor = if (sim.slotIndex == 0) CobaltSignal else AmberSim2
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isSelected) badgeColor.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant,
                    border = if (isSelected) androidx.compose.foundation.BorderStroke(1.dp, badgeColor) else null,
                    modifier = Modifier
                        .clickable {
                            viewModel.selectRoute(
                                if (sim.slotIndex == 0) CallTransport.SIM_1 else CallTransport.SIM_2
                            )
                        }
                        .testTag("sim_badge_${sim.slotIndex + 1}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.SimCard,
                            contentDescription = sim.displayName,
                            tint = badgeColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = sim.displayName,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }

            // Live SIP Balance & Registration Status Chip
            if (activeSip != null) {
                val regColor = when (activeSip.registrationStatus) {
                    SipRegistrationStatus.REGISTERED -> EmeraldRegistered
                    SipRegistrationStatus.CONNECTING -> AmberSim2
                    SipRegistrationStatus.FAILED -> CrimsonRecord
                    SipRegistrationStatus.DISABLED -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                val lowBal = activeSip.balance?.isLowBalance == true
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (state.selectedTransport == CallTransport.SIP) {
                        TealPulse.copy(alpha = 0.16f)
                    } else MaterialTheme.colorScheme.surfaceVariant,
                    border = if (state.selectedTransport == CallTransport.SIP) {
                        androidx.compose.foundation.BorderStroke(1.dp, TealPulse)
                    } else null,
                    modifier = Modifier
                        .clickable { viewModel.selectRoute(CallTransport.SIP, activeSip.id) }
                        .testTag("sip_balance_top_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(regColor)
                        )
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.Default.AccountBalanceWallet,
                            contentDescription = "SIP Balance",
                            tint = if (lowBal) AmberSim2 else TealPulse,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "${activeSip.displayName}: ${activeSip.balance?.amountText ?: "--"}",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            color = if (lowBal) AmberSim2 else MaterialTheme.colorScheme.onSurface
                        )
                        if (lowBal) {
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = "Low balance",
                                tint = AmberSim2,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        if (state.isRefreshingBalance) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 1.5.dp)
                        } else {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { viewModel.refreshBalances() }
                                    .padding(4.dp)
                                    .testTag("refresh_sip_balance_btn")
                            ) {
                                Icon(
                                    Icons.Default.Refresh,
                                    contentDescription = "Refresh SIP balance",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // AmarIP Login / Portal Quick Chip
            Surface(
                shape = RoundedCornerShape(50),
                color = TealPulse.copy(alpha = if (activeSip == null) 0.18f else 0.10f),
                border = BorderStroke(1.dp, TealPulse.copy(alpha = 0.45f)),
                modifier = Modifier
                    .clickable { showAmarIpLogin = true }
                    .testTag("dialer_amarip_login_chip")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Language,
                        contentDescription = "AmarIP Login",
                        tint = TealPulse,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (existingAmarIp == null) "AmarIP Login" else "AmarIP",
                        style = MaterialTheme.typography.labelLarge,
                        color = TealPulse,
                        maxLines = 1
                    )
                }
            }

            // Smart Tools: BD USSD, Fake Call Timer, Callback Reminder & Sticky Note
            Surface(
                shape = RoundedCornerShape(50),
                color = AmberSim2.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, AmberSim2.copy(alpha = 0.48f)),
                modifier = Modifier
                    .clickable { showSmartTools = true }
                    .testTag("dialer_smart_tools_chip")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "⚡ USSD / Tools",
                        style = MaterialTheme.typography.labelLarge,
                        color = AmberSim2,
                        maxLines = 1
                    )
                }
            }
        }

        // Default Dialer prompt banner if not yet default
        if (!state.isDefaultDialer) {
            Spacer(Modifier.height(8.dp))
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                border = BorderStroke(1.dp, TealPulse.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Set Nihad Caller as Default Dialer for In-Call UI & Dual SIM",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { onRequestDefaultDialer(RoleManager.ROLE_DIALER) },
                        modifier = Modifier.testTag("set_default_dialer_btn")
                    ) {
                        Text("Set Default", color = TealPulse, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        state.statusBanner?.let { msg ->
            Spacer(Modifier.height(6.dp))
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(msg, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { viewModel.dismissBanner() }) { Text("OK") }
                }
            }
        }

        if (activeSip != null && activeSip.registrationStatus == SipRegistrationStatus.FAILED && activeSip.statusDetail.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Surface(
                color = CrimsonRecord.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, CrimsonRecord.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${activeSip.displayName}: ${activeSip.statusDetail}",
                        color = CrimsonRecord,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { showAmarIpLogin = true }) {
                        Text("Fix Login")
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Truecaller Live Caller ID & Spam Detection Strip while dialing
        AnimatedVisibility(visible = state.liveCallerId != null) {
            state.liveCallerId?.let { cid ->
                val cidColor = when {
                    cid.isSpam -> CrimsonRecord
                    cid.isVerified -> EmeraldRegistered
                    else -> CobaltSignal
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cidColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, cidColor.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .clickable { taggingDialogNumber = cid.displayNumber }
                        .testTag("dialer_live_caller_id_card")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    color = cidColor.copy(alpha = 0.22f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = when {
                                            cid.isSpam -> "⚠ ${cid.category.label.uppercase()} (${cid.spamScore}%)"
                                            cid.isVerified -> "✓ ${cid.category.label.uppercase()}"
                                            else -> "TRUE ID"
                                        },
                                        color = cidColor,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = cid.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (cid.operatorOrRegion.isNotBlank()) {
                                Text(
                                    text = buildString {
                                        append(cid.operatorOrRegion)
                                        if (cid.isSpam && cid.spamReportsCount > 0) {
                                            append(" · ${cid.spamReportsCount} spam reports")
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!state.liveStickyNote.isNullOrBlank()) {
                                Text(
                                    text = "📌 Note: ${state.liveStickyNote}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AmberSim2,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    copyNumberToClipboard(context, cid.displayNumber) {
                                        viewModel.showBanner("Copied: $it")
                                    }
                                },
                                modifier = Modifier.size(32.dp).testTag("live_caller_id_copy_btn")
                            ) {
                                Icon(
                                    Icons.Default.ContentCopy,
                                    contentDescription = "Copy Number",
                                    tint = cidColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            TextButton(
                                onClick = { IncomingCallAlertHelper.openWhatsAppDirect(context, cid.displayNumber) },
                                contentPadding = PaddingValues(horizontal = 6.dp)
                            ) {
                                Text("WhatsApp", color = EmeraldRegistered, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            TextButton(
                                onClick = { taggingDialogNumber = cid.displayNumber },
                                contentPadding = PaddingValues(horizontal = 6.dp)
                            ) {
                                Text(
                                    text = if (cid.isSpam) "Edit" else "Tag",
                                    color = cidColor,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // T9 Contact Suggestion Strip when typing
        AnimatedVisibility(visible = state.matchingContacts.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                items(state.matchingContacts, key = { it.id }) { contact ->
                    val primaryNum = contact.phoneNumbers.firstOrNull().orEmpty()
                    AssistChip(
                        onClick = {
                            if (primaryNum.isNotBlank()) {
                                viewModel.setNumber(primaryNum)
                                viewModel.placeCall(primaryNum, contact.name)
                            }
                        },
                        modifier = Modifier.animateItem(),
                        label = {
                            Column {
                                Text(contact.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    primaryNum,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    )
                }
            }
        }

        // Truecaller-Style Post-Call Summary Banner after a call ends
        AnimatedVisibility(visible = state.postCallSummary != null) {
            state.postCallSummary?.let { summary ->
                val isSpam = summary.callerIdProfile?.isSpam == true
                val accent = if (isSpam) CrimsonRecord else TealPulse
                Card(
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.2.dp, accent.copy(alpha = 0.55f)),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .testTag("post_call_summary_card")
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Post-Call Summary · ${summary.routeLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent,
                                    fontWeight = FontWeight.Bold
                                )
                                val summaryDisplayName = summary.contactName?.trim()?.takeIf { it.isNotBlank() }
                                    ?: summary.callerIdProfile
                                        ?.takeIf { it.isFromContacts || it.isVerified || it.isSpam }
                                        ?.name
                                        ?.trim()
                                        ?.takeIf {
                                            it.isNotBlank() &&
                                                !it.startsWith("Unknown", ignoreCase = true) &&
                                                !it.equals(summary.callerIdProfile.operatorOrRegion.trim(), ignoreCase = true)
                                        }
                                Text(
                                    text = summaryDisplayName ?: summary.number.ifBlank { "Unknown Number" },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = buildString {
                                        append(summary.number)
                                        append(" · ")
                                        append(formatDurationBadge(summary.durationSeconds))
                                        val op = summary.callerIdProfile?.operatorOrRegion.orEmpty()
                                        if (op.isNotBlank()) append(" · $op")
                                    },
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { viewModel.dismissPostCallSummary() }) {
                                Icon(Icons.Default.Close, contentDescription = "Close summary")
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AssistChip(
                                onClick = {
                                    viewModel.dismissPostCallSummary()
                                    viewModel.placeCall(summary.number, summary.contactName)
                                },
                                leadingIcon = { Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(15.dp), tint = TealPulse) },
                                label = { Text("Call") }
                            )
                            AssistChip(
                                onClick = {
                                    viewModel.dismissPostCallSummary()
                                    IncomingCallAlertHelper.openWhatsAppDirect(context, summary.number)
                                },
                                label = { Text("WhatsApp", color = EmeraldRegistered, fontWeight = FontWeight.SemiBold) }
                            )
                            AssistChip(
                                onClick = {
                                    viewModel.dismissPostCallSummary()
                                    onOpenChat(summary.number)
                                },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Message, contentDescription = null, modifier = Modifier.size(15.dp), tint = CobaltSignal) },
                                label = { Text("SMS") }
                            )
                            AssistChip(
                                onClick = {
                                    copyNumberToClipboard(context, summary.number) {
                                        viewModel.showBanner("Copied: $it")
                                    }
                                },
                                leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp), tint = TealPulse) },
                                label = { Text("Copy") }
                            )
                            if (summary.contactName.isNullOrBlank()) {
                                AssistChip(
                                    onClick = {
                                        launchSaveContactIntent(
                                            context = context,
                                            number = summary.number,
                                            suggestedName = summary.callerIdProfile?.name?.takeIf { !it.startsWith("Unknown") }
                                        )
                                        viewModel.dismissPostCallSummary()
                                    },
                                    leadingIcon = { Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(15.dp), tint = EmeraldRegistered) },
                                    label = { Text("Save") }
                                )
                            }
                            AssistChip(
                                onClick = {
                                    taggingDialogNumber = summary.number
                                    viewModel.dismissPostCallSummary()
                                },
                                leadingIcon = { Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(15.dp), tint = CrimsonRecord) },
                                label = { Text("Spam") }
                            )
                        }
                    }
                }
            }
        }

        // Call Log Filter Tabs: All / Missed / AmarIP SIP / Spam / Recorded
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
        ) {
            items(CallLogFilter.entries, key = { it.name }) { filter ->
                val selected = state.selectedLogFilter == filter
                val chipColor = when (filter) {
                    CallLogFilter.SPAM -> CrimsonRecord
                    CallLogFilter.MISSED -> AmberSim2
                    CallLogFilter.SIP -> TealPulse
                    CallLogFilter.RECORDED -> CobaltSignal
                    CallLogFilter.ALL -> TealPulse
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (selected) chipColor.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = if (selected) BorderStroke(1.dp, chipColor) else null,
                    modifier = Modifier
                        .clickable { viewModel.setLogFilter(filter) }
                        .testTag("call_log_filter_${filter.name.lowercase()}")
                ) {
                    Text(
                        text = filter.label,
                        color = if (selected) chipColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
            item {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = TealPulse.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, TealPulse.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .clickable { syncDeviceCallLogs() }
                        .testTag("sync_call_log_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "Sync Call Log",
                            tint = TealPulse,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Sync",
                            color = TealPulse,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        // Recents / Filtered Call Log List
        Box(modifier = Modifier.weight(1f)) {
            if (state.matchingRecents.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Default.PhoneInTalk,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (state.dialedNumber.isBlank() && state.selectedLogFilter == CallLogFilter.ALL) {
                            "No recent calls"
                        } else {
                            "No ${state.selectedLogFilter.label.lowercase()} calls found"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (state.dialedNumber.isBlank() && state.selectedLogFilter == CallLogFilter.ALL) {
                        Spacer(Modifier.height(10.dp))
                        androidx.compose.material3.OutlinedButton(
                            onClick = { syncDeviceCallLogs() },
                            shape = CircleShape,
                            modifier = Modifier.testTag("empty_sync_call_log_btn")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = TealPulse)
                            Spacer(Modifier.width(6.dp))
                            Text("Sync Phone Call Log", color = TealPulse)
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(state.matchingRecents, key = { it.id }) { log ->
                        val swipeState = rememberSwipeToDismissBoxState(
                            confirmValueChange = { value ->
                                when (value) {
                                    SwipeToDismissBoxValue.StartToEnd -> {
                                        viewModel.placeCall(log.number, log.contactName)
                                        false
                                    }
                                    SwipeToDismissBoxValue.EndToStart -> {
                                        onOpenChat(log.number)
                                        false
                                    }
                                    SwipeToDismissBoxValue.Settled -> true
                                }
                            }
                        )
                        SwipeToDismissBox(
                            state = swipeState,
                            modifier = Modifier.animateItem(),
                            backgroundContent = {
                                val isCall = swipeState.dismissDirection == SwipeToDismissBoxValue.StartToEnd
                                val isMsg = swipeState.dismissDirection == SwipeToDismissBoxValue.EndToStart
                                val bg = when {
                                    isCall -> EmeraldRegistered.copy(alpha = 0.22f)
                                    isMsg -> CobaltSignal.copy(alpha = 0.22f)
                                    else -> Color.Transparent
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(bg)
                                        .padding(horizontal = 20.dp),
                                    horizontalArrangement = if (isCall) Arrangement.Start else Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (isCall) {
                                        Icon(Icons.Default.Call, contentDescription = null, tint = EmeraldRegistered)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Call", color = EmeraldRegistered, fontWeight = FontWeight.Bold)
                                    } else if (isMsg) {
                                        Text("SMS", color = CobaltSignal, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.width(6.dp))
                                        Icon(Icons.AutoMirrored.Filled.Message, contentDescription = null, tint = CobaltSignal)
                                    }
                                }
                            }
                        ) {
                            CallLogRow(
                                item = log,
                                onCall = { viewModel.placeCall(log.number, log.contactName) },
                                onCopy = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    copyNumberToClipboard(context, log.number) {
                                        viewModel.showBanner("Copied: $it")
                                    }
                                },
                                onMessage = { onOpenChat(log.number) },
                                onWhatsApp = { IncomingCallAlertHelper.openWhatsAppDirect(context, log.number) },
                                onSaveContact = {
                                    launchSaveContactIntent(
                                        context = context,
                                        number = log.number,
                                        suggestedName = log.callerIdProfile?.name?.takeIf { !it.startsWith("Unknown") }
                                    )
                                },
                                onTagCaller = { taggingDialogNumber = log.number },
                                onBlock = { viewModel.blockNumber(log.number) },
                                onDelete = { viewModel.deleteCallLog(log.id) }
                            )
                        }
                    }
                }
            }

            if (!state.keypadExpanded) {
                FloatingActionButton(
                    onClick = { viewModel.toggleKeypad() },
                    containerColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .testTag("show_keypad_fab")
                ) {
                    Icon(Icons.Default.Dialpad, contentDescription = "Show Dialpad")
                }
            }
        }

        // Signature Glowing Glass T9 Dialer Keypad + Action Row
        AnimatedVisibility(visible = state.keypadExpanded) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f),
                tonalElevation = 10.dp,
                shadowElevation = 14.dp,
                border = BorderStroke(
                    1.2.dp,
                    Brush.horizontalGradient(
                        listOf(
                            TealPulse.copy(alpha = 0.48f),
                            CobaltSignal.copy(alpha = 0.35f),
                            TealPulse.copy(alpha = 0.48f)
                        )
                    )
                ),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    TealPulse.copy(alpha = 0.07f),
                                    Color.Transparent
                                )
                            )
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(TealPulse.copy(alpha = 0.45f))
                    )
                    Spacer(Modifier.height(6.dp))

                    // Glowing Number Display Pill (Tap/Long-press to Copy or Paste + dedicated Copy/Paste buttons)
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(
                            1.dp,
                            if (state.dialedNumber.isNotBlank()) TealPulse.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            IconButton(
                                onClick = { viewModel.toggleKeypad() },
                                modifier = Modifier
                                    .size(38.dp)
                                    .testTag("collapse_keypad_btn")
                            ) {
                                Icon(
                                    Icons.Default.ExpandMore,
                                    contentDescription = "Hide keypad",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .combinedClickable(
                                        onClick = {
                                            if (state.dialedNumber.isNotBlank()) {
                                                copyNumberToClipboard(context, state.dialedNumber) {
                                                    viewModel.showBanner("Copied: $it")
                                                }
                                            } else {
                                                pasteNumberFromClipboard(context)?.let { pasted ->
                                                    viewModel.setNumber(pasted)
                                                    viewModel.showBanner("Pasted: $pasted")
                                                }
                                            }
                                        },
                                        onLongClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            if (state.dialedNumber.isNotBlank()) {
                                                copyNumberToClipboard(context, state.dialedNumber) {
                                                    viewModel.showBanner("Copied: $it")
                                                }
                                            } else {
                                                pasteNumberFromClipboard(context)?.let { pasted ->
                                                    viewModel.setNumber(pasted)
                                                    viewModel.showBanner("Pasted: $pasted")
                                                }
                                            }
                                        }
                                    )
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                    .testTag("dialer_number_display")
                            ) {
                                Text(
                                    text = state.dialedNumber.ifBlank { "Enter or Paste number" },
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = if (state.dialedNumber.isBlank()) 15.sp else 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (state.dialedNumber.isBlank()) {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                    } else MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (state.dialedNumber.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        copyNumberToClipboard(context, state.dialedNumber) {
                                            viewModel.showBanner("Copied: $it")
                                        }
                                    },
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("dialer_copy_number_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Copy number",
                                        tint = TealPulse,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else {
                                IconButton(
                                    onClick = {
                                        val pasted = pasteNumberFromClipboard(context)
                                        if (pasted != null) {
                                            viewModel.setNumber(pasted)
                                            viewModel.showBanner("Pasted: $pasted")
                                        } else {
                                            Toast.makeText(context, "Clipboard has no phone number", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("dialer_paste_number_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentPaste,
                                        contentDescription = "Paste number",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            IconButton(
                                onClick = { viewModel.backspace() },
                                enabled = state.dialedNumber.isNotEmpty(),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Backspace,
                                    contentDescription = "Quick backspace",
                                    tint = if (state.dialedNumber.isNotEmpty()) TealPulse
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    val keypadRows = listOf(
                        listOf("1" to "VOICEMAIL", "2" to "ABC", "3" to "DEF"),
                        listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
                        listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
                        listOf("*" to "", "0" to "+", "#" to "")
                    )

                    keypadRows.forEach { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.5.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            row.forEach { (digit, letters) ->
                                SmoothDialKey(
                                    digit = digit,
                                    letters = letters,
                                    onTap = { viewModel.appendDigit(digit) },
                                    onLongTap = {
                                        if (digit == "0") {
                                            viewModel.appendDigit("+")
                                        } else {
                                            digit.toIntOrNull()?.let { d ->
                                                if (d in 2..9) viewModel.triggerSpeedDial(d)
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("dialpad_key_$digit")
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    val routeLabel = when (state.selectedTransport) {
                        CallTransport.SIM_1 -> "SIM 1"
                        CallTransport.SIM_2 -> "SIM 2"
                        CallTransport.SIP -> activeSip?.displayName ?: "AmarIP"
                    }
                    val routeColor = when (state.selectedTransport) {
                        CallTransport.SIM_1 -> CobaltSignal
                        CallTransport.SIM_2 -> AmberSim2
                        CallTransport.SIP -> TealPulse
                    }

                    // 3-Slot Action Row: Route Switcher · Glowing Gradient Call Button · Backspace
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.weight(0.95f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = routeColor.copy(alpha = 0.16f),
                                border = BorderStroke(1.2.dp, routeColor.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable { routeMenuExpanded = true }
                                    .testTag("dial_route_switcher_btn")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        Icons.Default.SwapHoriz,
                                        contentDescription = "Switch route",
                                        tint = routeColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = routeLabel,
                                        color = routeColor,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = routeMenuExpanded,
                                onDismissRequest = { routeMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("SIM 1 (${state.simSlots.getOrNull(0)?.carrierName ?: "Primary"})") },
                                    onClick = {
                                        viewModel.selectRoute(CallTransport.SIM_1)
                                        routeMenuExpanded = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("SIM 2 (${state.simSlots.getOrNull(1)?.carrierName ?: "Secondary"})") },
                                    onClick = {
                                        viewModel.selectRoute(CallTransport.SIM_2)
                                        routeMenuExpanded = false
                                    }
                                )
                                state.sipAccounts.filter { it.enabled }.forEach { sip: SipAccount ->
                                    DropdownMenuItem(
                                        text = {
                                            Text("SIP: ${sip.displayName} (${sip.balance?.amountText ?: sip.registrationStatus.name})")
                                        },
                                        onClick = {
                                            viewModel.selectRoute(CallTransport.SIP, sip.id)
                                            routeMenuExpanded = false
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Login AmarIP (amarip.net)") },
                                    onClick = {
                                        routeMenuExpanded = false
                                        showAmarIpLogin = true
                                    }
                                )
                            }
                        }

                        // Signature Hero Call Button with Route Label
                        val callInteraction = remember { MutableInteractionSource() }
                        val callPressed by callInteraction.collectIsPressedAsState()
                        val callScale by animateFloatAsState(
                            targetValue = if (callPressed) 0.94f else 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            ),
                            label = "call_btn_scale"
                        )
                        val callColors = when (state.selectedTransport) {
                            CallTransport.SIM_1 -> listOf(CobaltSignal, Color(0xFF2563EB))
                            CallTransport.SIM_2 -> listOf(AmberSim2, Color(0xFFD97706))
                            CallTransport.SIP -> listOf(TealPulse, EmeraldRegistered)
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1.5f)
                                .height(56.dp)
                                .graphicsLayer {
                                    scaleX = callScale
                                    scaleY = callScale
                                }
                                .shadow(10.dp, RoundedCornerShape(20.dp), ambientColor = callColors.first(), spotColor = callColors.first())
                                .clip(RoundedCornerShape(20.dp))
                                .background(Brush.horizontalGradient(callColors))
                                .clickable(
                                    interactionSource = callInteraction,
                                    indication = androidx.compose.material3.ripple(color = Color.White),
                                    onClick = { viewModel.placeCall() }
                                )
                                .testTag("dial_call_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Call,
                                    contentDescription = "Call",
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "CALL · $routeLabel",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1
                                )
                            }
                        }

                        // Clear / Backspace Pill
                        val bsInteraction = remember { MutableInteractionSource() }
                        val bsPressed by bsInteraction.collectIsPressedAsState()
                        val bsScale by animateFloatAsState(
                            targetValue = if (bsPressed) 0.92f else 1f,
                            animationSpec = spring(dampingRatio = 0.65f, stiffness = 500f),
                            label = "bs_scale"
                        )
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(
                                alpha = if (state.dialedNumber.isNotEmpty()) 0.75f else 0.35f
                            ),
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier
                                .weight(0.75f)
                                .height(56.dp)
                                .graphicsLayer {
                                    scaleX = bsScale
                                    scaleY = bsScale
                                }
                                .clip(RoundedCornerShape(18.dp))
                                .combinedClickable(
                                    interactionSource = bsInteraction,
                                    indication = androidx.compose.material3.ripple(),
                                    onClick = { viewModel.backspace() },
                                    onLongClick = { viewModel.clearDigits() }
                                )
                                .testTag("dialer_backspace_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Backspace,
                                    contentDescription = "Backspace",
                                    tint = if (state.dialedNumber.isNotEmpty()) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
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
                viewModel.connectAmarIpAccount(
                    existingId = existingAmarIp?.id ?: 0L,
                    displayName = name,
                    username = user,
                    password = pass,
                    domain = domain,
                    port = port,
                    transport = transport,
                    balanceUrl = balUrl,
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

    if (showSmartTools) {
        SmartToolsDialog(
            initialNumber = state.dialedNumber,
            initialNote = state.liveStickyNote.orEmpty(),
            callLogs = state.callLogs,
            onDismiss = { showSmartTools = false },
            onDialUssd = { code -> viewModel.dialUssdCode(code) },
            onScheduleFakeCall = { name, num, delaySec ->
                viewModel.scheduleFakeCall(name, num, delaySec)
            },
            onSaveStickyNote = { num, note ->
                viewModel.saveStickyNote(num, note)
            },
            onScheduleReminder = { num, note, delayMin ->
                viewModel.scheduleCallReminder(num, null, note, delayMin)
            }
        )
    }

    taggingDialogNumber?.let { targetNum ->
        CallerIdTagDialog(
            number = targetNum,
            initialName = state.liveCallerId?.takeIf { it.displayNumber == targetNum }?.name ?: "",
            initialStickyNote = viewModel.getStickyNote(targetNum),
            onOpenWhatsApp = {
                com.example.service.telecom.IncomingCallAlertHelper.openWhatsAppDirect(context, targetNum)
            },
            onDismiss = { taggingDialogNumber = null },
            onSave = { name, category, isSpam, alsoBlock, stickyNote ->
                viewModel.saveCallerIdTag(
                    number = targetNum,
                    name = name,
                    category = category,
                    isSpam = isSpam,
                    alsoBlock = alsoBlock
                )
                viewModel.saveStickyNote(targetNum, stickyNote)
                taggingDialogNumber = null
            }
        )
    }
}

@Composable
private fun CallerIdTagDialog(
    number: String,
    initialName: String,
    initialStickyNote: String,
    onOpenWhatsApp: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (String, com.example.domain.model.CallerIdCategory, Boolean, Boolean, String) -> Unit
) {
    var name by remember { mutableStateOf(initialName.takeIf { !it.startsWith("Unknown") } ?: "") }
    var stickyNote by remember { mutableStateOf(initialStickyNote) }
    var selectedCategory by remember { mutableStateOf(com.example.domain.model.CallerIdCategory.VERIFIED) }
    var markAsSpam by remember { mutableStateOf(false) }
    var alsoBlock by remember { mutableStateOf(false) }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Truecaller ID, Note & Spam", style = MaterialTheme.typography.titleLarge)
                    Text(number, fontFamily = JetBrainsMonoFamily, color = TealPulse, fontSize = 13.sp)
                }
                androidx.compose.material3.OutlinedButton(
                    onClick = onOpenWhatsApp,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("tag_dialog_whatsapp_btn")
                ) {
                    Text("WhatsApp", color = EmeraldRegistered, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                androidx.compose.material3.OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Caller / Business Name") },
                    placeholder = { Text("e.g. Pathao Rider / Fake Loan Scam") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                androidx.compose.material3.OutlinedTextField(
                    value = stickyNote,
                    onValueChange = { stickyNote = it },
                    label = { Text("Sticky Caller Note (pops up on call)") },
                    placeholder = { Text("e.g. Delivery address / Meeting reminder") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("tag_dialog_sticky_note_input")
                )

                Text("Select Category:", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    com.example.domain.model.CallerIdCategory.entries.forEach { cat ->
                        val isSpamCat = cat == com.example.domain.model.CallerIdCategory.SPAM ||
                            cat == com.example.domain.model.CallerIdCategory.SCAM_FRAUD ||
                            cat == com.example.domain.model.CallerIdCategory.TELEMARKETING
                        androidx.compose.material3.FilterChip(
                            selected = selectedCategory == cat,
                            onClick = {
                                selectedCategory = cat
                                markAsSpam = isSpamCat
                                if (isSpamCat) alsoBlock = true
                            },
                            label = { Text(cat.label) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Report as Spam / Fraud", color = CrimsonRecord, fontWeight = FontWeight.SemiBold)
                    androidx.compose.material3.Switch(
                        checked = markAsSpam,
                        onCheckedChange = {
                            markAsSpam = it
                            if (it && selectedCategory == com.example.domain.model.CallerIdCategory.VERIFIED) {
                                selectedCategory = com.example.domain.model.CallerIdCategory.SPAM
                            }
                        }
                    )
                }

                if (markAsSpam) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto-block future calls", style = MaterialTheme.typography.bodyMedium)
                        androidx.compose.material3.Switch(checked = alsoBlock, onCheckedChange = { alsoBlock = it })
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, selectedCategory, markAsSpam, alsoBlock, stickyNote) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (markAsSpam) CrimsonRecord else TealPulse
                )
            ) {
                Text(
                    text = if (markAsSpam) "Report Spam" else "Save",
                    color = if (markAsSpam) Color.White else Color.Black,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SmoothDialKey(
    digit: String,
    letters: String,
    onTap: () -> Unit,
    onLongTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.93f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "key_scale_$digit"
    )
    val bgColor by animateColorAsState(
        targetValue = if (isPressed) {
            TealPulse.copy(alpha = 0.24f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f)
        },
        label = "key_bg_$digit"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isPressed) {
            TealPulse.copy(alpha = 0.75f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        },
        label = "key_border_$digit"
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .height(54.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(color = TealPulse),
                onClick = onTap,
                onLongClick = onLongTap
            )
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = digit,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (letters.isNotEmpty()) {
                Text(
                    text = letters,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.1.sp,
                    color = TealPulse.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CallLogRow(
    item: CallLogItem,
    onCall: () -> Unit,
    onCopy: () -> Unit,
    onMessage: () -> Unit,
    onWhatsApp: () -> Unit,
    onSaveContact: () -> Unit,
    onTagCaller: () -> Unit,
    onBlock: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val dirIcon = when (item.direction) {
        CallDirection.INCOMING -> Icons.AutoMirrored.Filled.CallReceived
        CallDirection.OUTGOING -> Icons.AutoMirrored.Filled.CallMade
        CallDirection.MISSED, CallDirection.REJECTED, CallDirection.BLOCKED -> Icons.AutoMirrored.Filled.CallMissed
    }
    val cid = item.callerIdProfile
    val isSpam = item.isSpam || cid?.isSpam == true
    val isVerified = cid?.isVerified == true && !isSpam
    val dirColor = when {
        isSpam -> CrimsonRecord
        item.direction == CallDirection.MISSED || item.direction == CallDirection.BLOCKED -> CrimsonRecord
        item.direction == CallDirection.OUTGOING -> TealPulse
        else -> EmeraldRegistered
    }
    val transportColor = when (item.transport) {
        CallTransport.SIM_1 -> CobaltSignal
        CallTransport.SIM_2 -> AmberSim2
        CallTransport.SIP -> TealPulse
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            1.dp,
            if (isSpam) CrimsonRecord.copy(alpha = 0.45f) else transportColor.copy(alpha = 0.28f)
        ),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onCall,
                onLongClick = onCopy
            )
            .testTag("call_log_item_${item.id}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(dirColor.copy(alpha = 0.14f))
            ) {
                Icon(dirIcon, contentDescription = item.direction.name, tint = dirColor, modifier = Modifier.size(20.dp))
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                val rowName = item.contactName?.trim()?.takeIf { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) }
                    ?: cid?.takeIf { it.isFromContacts || it.isVerified || it.isSpam }
                        ?.name
                        ?.trim()
                        ?.takeIf {
                            it.isNotBlank() &&
                                !it.startsWith("Unknown", ignoreCase = true) &&
                                !it.equals(cid.operatorOrRegion.trim(), ignoreCase = true)
                        }
                val rowNumber = item.number.ifBlank { "Unknown Number" }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = rowName ?: rowNumber,
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = if (rowName == null) JetBrainsMonoFamily else null,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isSpam) {
                        Surface(
                            color = CrimsonRecord.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "SPAM",
                                color = CrimsonRecord,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    } else if (isVerified) {
                        Surface(
                            color = EmeraldRegistered.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "✓ ${cid?.category?.label ?: "VERIFIED"}",
                                color = EmeraldRegistered,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                if (rowName != null && rowName != rowNumber) {
                    Text(
                        text = rowNumber,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = transportColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = item.carrierOrAccountLabel.ifBlank { item.transport.name },
                            color = transportColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = buildString {
                            append(DateUtils.getRelativeTimeSpanString(item.timestampMillis).toString())
                            if (item.durationSeconds > 0L) {
                                append(" · ")
                                append(formatDurationBadge(item.durationSeconds))
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.hasRecording) {
                        Icon(
                            Icons.Default.FiberManualRecord,
                            contentDescription = "Recorded",
                            tint = CrimsonRecord,
                            modifier = Modifier.size(10.dp)
                        )
                    }
                }
            }

            IconButton(
                onClick = onCall,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    Icons.Default.Call,
                    contentDescription = "Call back",
                    tint = TealPulse,
                    modifier = Modifier.size(20.dp)
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("call_log_more_${item.id}")
                ) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = "More actions",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null, tint = TealPulse) },
                        text = { Text("Copy Number", fontWeight = FontWeight.SemiBold) },
                        onClick = {
                            menuExpanded = false
                            onCopy()
                        }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Message, contentDescription = null, tint = CobaltSignal) },
                        text = { Text("Send SMS / Chat") },
                        onClick = {
                            menuExpanded = false
                            onMessage()
                        }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.Language, contentDescription = null, tint = EmeraldRegistered) },
                        text = { Text("WhatsApp Direct", color = EmeraldRegistered, fontWeight = FontWeight.SemiBold) },
                        onClick = {
                            menuExpanded = false
                            onWhatsApp()
                        }
                    )
                    if (item.contactName.isNullOrBlank()) {
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Default.PersonAdd, contentDescription = null, tint = TealPulse) },
                            text = { Text("Save Contact") },
                            onClick = {
                                menuExpanded = false
                                onSaveContact()
                            }
                        )
                    }
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.Warning, contentDescription = null, tint = if (isSpam) CrimsonRecord else AmberSim2) },
                        text = { Text("Caller ID / Sticky Note / Spam") },
                        onClick = {
                            menuExpanded = false
                            onTagCaller()
                        }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.Block, contentDescription = null, tint = CrimsonRecord) },
                        text = { Text("Block Number") },
                        onClick = {
                            menuExpanded = false
                            onBlock()
                        }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                        text = { Text("Delete Log") },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

private fun formatDurationBadge(seconds: Long): String {
    if (seconds <= 0L) return "0s"
    val mins = seconds / 60
    val secs = seconds % 60
    return if (mins > 0) "${mins}m ${secs}s" else "${secs}s"
}

private fun launchSaveContactIntent(context: Context, number: String, suggestedName: String?) {
    runCatching {
        val intent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
            type = ContactsContract.RawContacts.CONTENT_TYPE
            putExtra(ContactsContract.Intents.Insert.PHONE, number)
            if (!suggestedName.isNullOrBlank()) {
                putExtra(ContactsContract.Intents.Insert.NAME, suggestedName)
            }
        }
        context.startActivity(intent)
    }
}

private fun copyNumberToClipboard(
    context: Context,
    number: String,
    onCopied: (String) -> Unit = {}
) {
    val clean = number.trim()
    if (clean.isEmpty()) return
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("Phone Number", clean))
    Toast.makeText(context, "Copied: $clean", Toast.LENGTH_SHORT).show()
    onCopied(clean)
}

private fun pasteNumberFromClipboard(context: Context): String? {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val raw = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
    if (raw.isEmpty()) return null
    val sanitized = raw.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
    return sanitized.ifBlank { null }
}
