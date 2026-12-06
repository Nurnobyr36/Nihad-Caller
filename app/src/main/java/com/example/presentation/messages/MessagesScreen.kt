package com.example.presentation.messages

import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import com.example.ui.theme.AppIcons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.MessageChannel
import com.example.domain.model.MessageDeliveryStatus
import com.example.domain.model.MessageItem
import com.example.domain.model.MessageThread
import com.example.domain.model.SmsCategoryFilter
import com.example.ui.theme.AmberSim2
import com.example.ui.theme.CobaltSignal
import com.example.ui.theme.CrimsonRecord
import com.example.ui.theme.EmeraldRegistered
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.TealPulse
import com.example.ui.theme.appStrings

@Composable
fun MessagesScreen(
    onOpenThread: (String) -> Unit,
    onRequestDefaultSms: (String) -> Unit,
    refreshTrigger: Int = 0,
    viewModel: MessagesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = appStrings()
    val context = LocalContext.current
    var showNewDialog by remember { mutableStateOf(false) }

    LaunchedEffect(refreshTrigger) {
        if (refreshTrigger > 0) {
            viewModel.syncMessages()
        }
    }

    Box(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Column(modifier = Modifier.fillMaxSize()) {
            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = { viewModel.setSearchQuery(it) },
                    placeholder = { Text(strings.searchMessagesHint) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("messages_search_input")
                )
                IconButton(
                    onClick = { viewModel.syncMessages() },
                    modifier = Modifier.testTag("sync_messages_btn")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Sync SMS")
                }
            }

            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SmsCategoryFilter.entries.forEach { cat ->
                    FilterChip(
                        selected = state.selectedCategory == cat,
                        onClick = { viewModel.setCategoryFilter(cat) },
                        label = { Text(cat.label) },
                        modifier = Modifier.testTag("sms_category_chip_${cat.name}")
                    )
                }
                FilterChip(
                    selected = false,
                    onClick = { viewModel.cleanupOldOtps() },
                    leadingIcon = {
                        Icon(
                            AppIcons.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = AmberSim2
                        )
                    },
                    label = { Text(strings.cleanOldOtps) },
                    modifier = Modifier.testTag("clean_old_otps_chip")
                )
            }

            state.statusMessage?.let { msg ->
                Spacer(Modifier.height(4.dp))
                Surface(
                    color = EmeraldRegistered.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = EmeraldRegistered,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { viewModel.clearStatusMessage() },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = EmeraldRegistered, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            if (!state.isDefaultSmsApp) {
                Spacer(Modifier.height(8.dp))
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    border = BorderStroke(1.dp, CobaltSignal.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = strings.setDefaultSms,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                runCatching {
                                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.fromParts("package", context.packageName, null)
                                    }
                                    context.startActivity(intent)
                                }
                            },
                            modifier = Modifier.testTag("open_app_info_sms_btn")
                        ) { Text(strings.appInfoBtn, color = AmberSim2) }
                        TextButton(
                            onClick = { onRequestDefaultSms(RoleManager.ROLE_SMS) },
                            modifier = Modifier.testTag("set_default_sms_btn")
                        ) { Text(strings.setDefaultBtn, color = TealPulse, fontWeight = FontWeight.Bold) }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            if (state.threads.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(AppIcons.Forum, contentDescription = null, modifier = Modifier.size(48.dp), tint = CobaltSignal)
                    Spacer(Modifier.height(8.dp))
                    Text(strings.noMessagesYet, style = MaterialTheme.typography.titleMedium)
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 80.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.threads, key = { it.threadAddress }) { thread ->
                        ThreadCard(
                            thread = thread,
                            onClick = { onOpenThread(thread.threadAddress) },
                            onCall = { viewModel.callParticipant(thread.threadAddress) },
                            onDelete = { viewModel.deleteThread(thread.threadAddress) },
                            onCopyOtp = { otp -> copyToClipboard(context, otp) }
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showNewDialog = true },
            containerColor = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("new_message_fab")
        ) {
            Icon(AppIcons.AddComment, contentDescription = "New message")
        }
    }

    if (showNewDialog) {
        var address by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewDialog = false },
            title = { Text(strings.newChatTitle) },
            text = {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Phone number or SIP user@domain") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("new_chat_address_input")
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = address.trim()
                    if (clean.isNotEmpty()) {
                        showNewDialog = false
                        onOpenThread(clean)
                    }
                }) { Text(strings.openChatBtn) }
            },
            dismissButton = {
                TextButton(onClick = { showNewDialog = false }) { Text(strings.cancelBtn) }
            }
        )
    }
}

@Composable
private fun ThreadCard(
    thread: MessageThread,
    onClick: () -> Unit,
    onCall: () -> Unit,
    onDelete: () -> Unit,
    onCopyOtp: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val cid = thread.callerIdProfile
    val isSpam = cid?.isSpam == true
    val isVerified = cid?.isVerified == true && !isSpam
    val chColor = when {
        isSpam -> CrimsonRecord
        thread.lastChannel == MessageChannel.SMS_SIM_1 -> CobaltSignal
        thread.lastChannel == MessageChannel.SMS_SIM_2 -> AmberSim2
        else -> TealPulse
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, chColor.copy(alpha = if (isSpam) 0.45f else 0.28f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("thread_item_${thread.threadAddress}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(chColor.copy(alpha = 0.16f))
                ) {
                    Text((thread.contactName ?: thread.threadAddress).take(1).uppercase(), fontWeight = FontWeight.Bold, color = chColor)
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = thread.contactName ?: thread.threadAddress,
                                style = MaterialTheme.typography.titleMedium,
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
                        Text(
                            text = DateUtils.getRelativeTimeSpanString(thread.lastTimestampMillis).toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = chColor.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = when (thread.lastChannel) {
                                    MessageChannel.SMS_SIM_1 -> "SIM 1"
                                    MessageChannel.SMS_SIM_2 -> "SIM 2"
                                    MessageChannel.SIP_MESSAGE -> "SIP IM"
                                },
                                color = chColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = thread.lastMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (thread.unreadCount > 0) {
                            Surface(color = TealPulse, shape = CircleShape) {
                                Text(
                                    text = "${thread.unreadCount}",
                                    color = Color.Black,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
                IconButton(onClick = onCall, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Call, contentDescription = "Call", tint = TealPulse, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete thread", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }

            thread.latestOtp?.let { otp ->
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = EmeraldRegistered.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .clickable { onCopyOtp(otp) }
                        .testTag("otp_copy_banner_$otp")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(AppIcons.ContentCopy, contentDescription = "Copy OTP", tint = EmeraldRegistered, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Copy OTP: $otp",
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldRegistered,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ChatThreadScreen(
    address: String,
    onBack: () -> Unit,
    viewModel: MessagesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val messages by viewModel.observeThread(address).collectAsStateWithLifecycle(initialValue = emptyList())
    val context = LocalContext.current
    val listState = rememberLazyListState()

    val resolvedContactName = remember(state.threads, address) {
        val key = com.example.data.repository.MessagingRepository.threadGroupKey(address)
        state.threads.firstOrNull {
            com.example.data.repository.MessagingRepository.threadGroupKey(it.threadAddress) == key
        }?.contactName?.takeIf { it.isNotBlank() }
    }

    var draft by remember { mutableStateOf("") }
    var selectedChannel by remember { mutableStateOf(MessageChannel.SMS_SIM_1) }
    var selectedSipId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(address) {
        viewModel.markThreadRead(address)
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    LaunchedEffect(state.sipAccounts) {
        if (selectedSipId == null) {
            selectedSipId = state.sipAccounts.firstOrNull { it.enabled }?.id
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Top Header with Direct Call & Delete Thread actions
        Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = resolvedContactName ?: address,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (resolvedContactName != null && resolvedContactName != address) {
                        Text(
                            text = address,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = { viewModel.callParticipant(address) },
                    modifier = Modifier.testTag("chat_call_btn")
                ) {
                    Icon(Icons.Default.Call, contentDescription = "Call $address", tint = TealPulse)
                }
                IconButton(
                    onClick = {
                        viewModel.deleteThread(address)
                        onBack()
                    },
                    modifier = Modifier.testTag("chat_delete_thread_btn")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete conversation", tint = CrimsonRecord)
                }
            }
        }

        // Messages List
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                ChatBubble(
                    msg = msg,
                    onCopyOtp = { copyToClipboard(context, it) }
                )
            }
        }

        // Reply Channel Selector (SIM 1, SIM 2, Active SIP Accounts)
        Surface(
            tonalElevation = 3.dp,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ChannelChip(
                        label = "SIM 1 SMS",
                        selected = selectedChannel == MessageChannel.SMS_SIM_1,
                        accent = CobaltSignal,
                        onClick = { selectedChannel = MessageChannel.SMS_SIM_1 }
                    )
                    ChannelChip(
                        label = "SIM 2 SMS",
                        selected = selectedChannel == MessageChannel.SMS_SIM_2,
                        accent = AmberSim2,
                        onClick = { selectedChannel = MessageChannel.SMS_SIM_2 }
                    )
                    state.sipAccounts.filter { it.enabled }.forEach { sip ->
                        ChannelChip(
                            label = "SIP: ${sip.displayName}",
                            selected = selectedChannel == MessageChannel.SIP_MESSAGE && selectedSipId == sip.id,
                            accent = TealPulse,
                            onClick = {
                                selectedChannel = MessageChannel.SIP_MESSAGE
                                selectedSipId = sip.id
                            }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    val chatStrings = appStrings()
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text(chatStrings.typeMessageHint) },
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_message_input")
                    )
                    Spacer(Modifier.width(8.dp))
                    IconButton(
                        onClick = {
                            if (draft.isNotBlank()) {
                                viewModel.sendMessage(address, resolvedContactName, draft, selectedChannel, selectedSipId)
                                draft = ""
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .testTag("chat_send_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelChip(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) accent.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant,
        border = if (selected) androidx.compose.foundation.BorderStroke(1.dp, accent) else null,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun ChatBubble(
    msg: MessageItem,
    onCopyOtp: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val align = if (msg.isOutgoing) Alignment.End else Alignment.Start
    val bg = if (msg.isOutgoing) {
        MaterialTheme.colorScheme.primaryContainer
    } else MaterialTheme.colorScheme.surfaceVariant

    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = align) {
        Surface(
            color = bg,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(msg.body, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = msg.channel.name.replace("SMS_", ""),
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (msg.isOutgoing) {
                        val tickIcon = when (msg.deliveryStatus) {
                            MessageDeliveryStatus.SENDING -> AppIcons.Schedule
                            MessageDeliveryStatus.SENT -> Icons.Default.Check
                            MessageDeliveryStatus.DELIVERED -> AppIcons.DoneAll
                            MessageDeliveryStatus.FAILED -> AppIcons.ErrorOutline
                            MessageDeliveryStatus.RECEIVED -> Icons.Default.Check
                        }
                        val tickTint = if (msg.deliveryStatus == MessageDeliveryStatus.FAILED) {
                            CrimsonRecord
                        } else if (msg.deliveryStatus == MessageDeliveryStatus.DELIVERED) {
                            TealPulse
                        } else MaterialTheme.colorScheme.onSurfaceVariant
                        Icon(tickIcon, contentDescription = msg.deliveryStatus.name, tint = tickTint, modifier = Modifier.size(14.dp))
                    }
                }
                msg.extractedOtp?.let { otp ->
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = { onCopyOtp(otp) }, contentPadding = PaddingValues(0.dp)) {
                        Icon(AppIcons.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copy OTP $otp", fontFamily = JetBrainsMonoFamily)
                    }
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("OTP", text))
}
