package com.example.presentation.dialer

import android.app.role.RoleManager
import android.text.format.DateUtils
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
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Language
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.CallDirection
import com.example.domain.model.CallLogItem
import com.example.domain.model.CallTransport
import com.example.domain.model.SipAccount
import com.example.domain.model.SipRegistrationStatus
import com.example.presentation.sip.AMARIP_DEFAULT_HOST
import com.example.presentation.sip.AmarIpSipLoginDialog
import com.example.presentation.sip.AmarIpWebPortalDialog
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
    viewModel: DialerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var routeMenuExpanded by remember { mutableStateOf(false) }
    var showAmarIpLogin by remember { mutableStateOf(false) }
    var showAmarIpPortal by remember { mutableStateOf(false) }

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
                        Spacer(Modifier.width(4.dp))
                        if (state.isRefreshingBalance) {
                            CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 1.5.dp)
                        } else {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = "Refresh SIP balance",
                                modifier = Modifier
                                    .size(15.dp)
                                    .clickable { viewModel.refreshBalances() }
                                    .testTag("refresh_sip_balance_btn")
                            )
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
        }

        // Default Dialer prompt banner if not yet default
        if (!state.isDefaultDialer) {
            Spacer(Modifier.height(8.dp))
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                ),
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
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { onRequestDefaultDialer(RoleManager.ROLE_DIALER) },
                        modifier = Modifier.testTag("set_default_dialer_btn")
                    ) {
                        Text("Set Default")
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

        Spacer(Modifier.height(8.dp))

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
                            viewModel.setNumber(primaryNum)
                            viewModel.placeCall(primaryNum, contact.name)
                        },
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
                        text = if (state.dialedNumber.isBlank()) "No recent calls" else "No matching calls",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(state.matchingRecents, key = { it.id }) { log ->
                        CallLogRow(
                            item = log,
                            onCall = { viewModel.placeCall(log.number, log.contactName) },
                            onBlock = { viewModel.blockNumber(log.number) },
                            onDelete = { viewModel.deleteCallLog(log.id) }
                        )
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

        // Smooth T9 Dialer Keypad + Minimal Action Row
        AnimatedVisibility(visible = state.keypadExpanded) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)),
                shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Subtle handle & clean number readout
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f))
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = { viewModel.toggleKeypad() },
                            modifier = Modifier.testTag("collapse_keypad_btn")
                        ) {
                            Icon(
                                Icons.Default.ExpandMore,
                                contentDescription = "Hide keypad",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Text(
                            text = state.dialedNumber,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 29.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp)
                        )

                        Spacer(Modifier.size(48.dp))
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )

                    Spacer(Modifier.height(6.dp))

                    val keypadRows = listOf(
                        listOf("1" to "", "2" to "ABC", "3" to "DEF"),
                        listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
                        listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
                        listOf("*" to "", "0" to "+", "#" to "")
                    )

                    keypadRows.forEach { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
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

                    // Clean 3-Slot Action Row: Route Switcher · Smooth Call Pill · Backspace
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            val routeLabel = when (state.selectedTransport) {
                                CallTransport.SIM_1 -> "SIM 1"
                                CallTransport.SIM_2 -> "SIM 2"
                                CallTransport.SIP -> activeSip?.displayName ?: "SIP"
                            }
                            val routeColor = when (state.selectedTransport) {
                                CallTransport.SIM_1 -> CobaltSignal
                                CallTransport.SIM_2 -> AmberSim2
                                CallTransport.SIP -> TealPulse
                            }
                            Surface(
                                shape = CircleShape,
                                color = routeColor.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, routeColor.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .clip(CircleShape)
                                    .clickable { routeMenuExpanded = true }
                                    .testTag("dial_route_switcher_btn")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        Icons.Default.SwapHoriz,
                                        contentDescription = "Switch route",
                                        tint = routeColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = routeLabel,
                                        color = routeColor,
                                        fontWeight = FontWeight.SemiBold,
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

                        // Smooth Hero Call Button (icon-first, zero extra text)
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
                            CallTransport.SIP -> listOf(TealPulse, Color(0xFF059669))
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1.35f)
                                .height(58.dp)
                                .graphicsLayer {
                                    scaleX = callScale
                                    scaleY = callScale
                                }
                                .shadow(8.dp, CircleShape, ambientColor = callColors.first(), spotColor = callColors.first())
                                .clip(CircleShape)
                                .background(Brush.horizontalGradient(callColors))
                                .clickable(
                                    interactionSource = callInteraction,
                                    indication = androidx.compose.material3.ripple(color = Color.White),
                                    onClick = { viewModel.placeCall() }
                                )
                                .testTag("dial_call_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Call,
                                contentDescription = "Call",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        // Smooth Backspace Pill
                        val bsInteraction = remember { MutableInteractionSource() }
                        val bsPressed by bsInteraction.collectIsPressedAsState()
                        val bsScale by animateFloatAsState(
                            targetValue = if (bsPressed) 0.92f else 1f,
                            animationSpec = spring(dampingRatio = 0.65f, stiffness = 500f),
                            label = "bs_scale"
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(
                                alpha = if (state.dialedNumber.isNotEmpty()) 0.7f else 0.3f
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                                .graphicsLayer {
                                    scaleX = bsScale
                                    scaleY = bsScale
                                }
                                .clip(CircleShape)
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
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "key_scale_$digit"
    )
    val bgColor by animateColorAsState(
        targetValue = if (isPressed) {
            TealPulse.copy(alpha = 0.20f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        label = "key_bg_$digit"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isPressed) {
            TealPulse.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
        },
        label = "key_border_$digit"
    )

    Surface(
        shape = CircleShape,
        color = bgColor,
        border = BorderStroke(0.8.dp, borderColor),
        modifier = modifier
            .height(58.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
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
                fontSize = 23.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (letters.isNotEmpty()) {
                Text(
                    text = letters,
                    fontSize = 8.5.sp,
                    letterSpacing = 0.9.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                )
            }
        }
    }
}

@Composable
private fun CallLogRow(
    item: CallLogItem,
    onCall: () -> Unit,
    onBlock: () -> Unit,
    onDelete: () -> Unit
) {
    val dirIcon = when (item.direction) {
        CallDirection.INCOMING -> Icons.AutoMirrored.Filled.CallReceived
        CallDirection.OUTGOING -> Icons.AutoMirrored.Filled.CallMade
        CallDirection.MISSED, CallDirection.REJECTED, CallDirection.BLOCKED -> Icons.AutoMirrored.Filled.CallMissed
    }
    val dirColor = when (item.direction) {
        CallDirection.MISSED, CallDirection.BLOCKED -> CrimsonRecord
        CallDirection.OUTGOING -> TealPulse
        else -> EmeraldRegistered
    }
    val transportColor = when (item.transport) {
        CallTransport.SIM_1 -> CobaltSignal
        CallTransport.SIM_2 -> AmberSim2
        CallTransport.SIP -> TealPulse
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCall)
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
                Text(
                    text = item.contactName ?: item.number,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
                        text = DateUtils.getRelativeTimeSpanString(item.timestampMillis).toString(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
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

            IconButton(onClick = onBlock) {
                Icon(Icons.Default.Block, contentDescription = "Block number", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Delete log", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
