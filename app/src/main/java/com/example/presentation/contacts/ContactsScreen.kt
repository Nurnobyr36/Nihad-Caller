package com.example.presentation.contacts

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.CallTransport
import com.example.domain.model.ContactItem
import com.example.service.telecom.IncomingCallAlertHelper
import com.example.ui.theme.AmberSim2
import com.example.ui.theme.CobaltSignal
import com.example.ui.theme.EmeraldRegistered
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.TealPulse

@Composable
fun ContactsScreen(
    onOpenChat: (String) -> Unit,
    viewModel: ContactsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showBlocklistDialog by remember { mutableStateOf(false) }
    var showAddCallerIdDialog by remember { mutableStateOf(false) }
    var showAddNewContactDialog by remember { mutableStateOf(false) }
    var speedDialTarget by remember { mutableStateOf<ContactItem?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp)
    ) {
        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = state.query,
                onValueChange = { viewModel.setQuery(it) },
                placeholder = { Text("Truecaller Lookup or Search Contacts...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("contacts_search_input")
            )
            IconButton(
                onClick = { showAddNewContactDialog = true },
                modifier = Modifier.testTag("add_new_contact_btn")
            ) {
                Icon(Icons.Default.PersonAdd, contentDescription = "Add Contact", tint = TealPulse)
            }
            IconButton(
                onClick = { viewModel.loadContacts() },
                modifier = Modifier.testTag("refresh_contacts_btn")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh contacts")
            }
            OutlinedButton(
                onClick = { showBlocklistDialog = true },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.testTag("open_blocklist_btn")
            ) {
                Icon(Icons.Default.Block, contentDescription = "Blocked numbers", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("${state.blockedNumbers.size}")
            }
        }

        Spacer(Modifier.height(10.dp))

        // Truecaller Shield & Community Directory Strip
        Card(
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, TealPulse.copy(alpha = 0.38f)),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Truecaller ID & Spam Shield",
                            style = MaterialTheme.typography.titleMedium,
                            color = TealPulse
                        )
                        Text(
                            text = if (state.autoBlockSpamEnabled) {
                                "Auto-blocking high-risk spam (${state.callerIdDirectory.size} IDs in directory)"
                            } else {
                                "Live Caller ID active (${state.callerIdDirectory.size} IDs in directory)"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = { showAddCallerIdDialog = true },
                        modifier = Modifier.testTag("add_caller_id_tag_btn")
                    ) {
                        Text("+ Tag ID / Spam", color = TealPulse, fontWeight = FontWeight.Bold)
                    }
                }

                state.liveQueryLookup?.let { lookup ->
                    val col = if (lookup.isSpam) com.example.ui.theme.CrimsonRecord else if (lookup.isVerified) com.example.ui.theme.EmeraldRegistered else CobaltSignal
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = col.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, col.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.callContact(
                                    lookup.displayNumber,
                                    lookup.name,
                                    state.defaultTransport,
                                    state.defaultSipAccountId
                                )
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${lookup.name} (${lookup.category.label})",
                                    fontWeight = FontWeight.Bold,
                                    color = col
                                )
                                Text(
                                    text = "${lookup.displayNumber} · ${lookup.operatorOrRegion}",
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(
                                    onClick = {
                                        IncomingCallAlertHelper.openWhatsAppDirect(context, lookup.displayNumber)
                                    },
                                    modifier = Modifier.testTag("contacts_lookup_whatsapp_btn")
                                ) {
                                    Text("WhatsApp", color = EmeraldRegistered, fontWeight = FontWeight.Bold)
                                }
                                Icon(Icons.Default.Call, contentDescription = "Call", tint = col)
                            }
                        }
                    }
                }

                if (state.matchedCallerIds.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.matchedCallerIds, key = { it.normalizedNumber }) { item ->
                            val chipTint = when {
                                item.isSpam -> com.example.ui.theme.CrimsonRecord
                                item.isVerified -> com.example.ui.theme.EmeraldRegistered
                                else -> CobaltSignal
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = chipTint.copy(alpha = 0.14f),
                                border = BorderStroke(0.8.dp, chipTint.copy(alpha = 0.45f)),
                                modifier = Modifier.clickable {
                                    viewModel.callContact(
                                        item.displayNumber,
                                        item.name,
                                        state.defaultTransport,
                                        state.defaultSipAccountId
                                    )
                                }
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                    Text(
                                        text = if (item.isSpam) "⚠ ${item.name}" else "✓ ${item.name}",
                                        color = chipTint,
                                        fontWeight = FontWeight.SemiBold,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        text = "${item.displayNumber} · ${item.category.label}",
                                        fontFamily = JetBrainsMonoFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val starredContacts = remember(state.contacts) { state.contacts.filter { it.isStarred } }
        if (starredContacts.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Star, contentDescription = null, tint = AmberSim2, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Favorites", style = MaterialTheme.typography.labelLarge, color = AmberSim2)
            }
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(starredContacts, key = { "fav_${it.id}" }) { fav ->
                    val num = fav.phoneNumbers.firstOrNull().orEmpty()
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = AmberSim2.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, AmberSim2.copy(alpha = 0.45f)),
                        modifier = Modifier.clickable(enabled = num.isNotBlank()) {
                            viewModel.callContact(num, fav.name, state.defaultTransport, state.defaultSipAccountId)
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Star, contentDescription = null, tint = AmberSim2, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(fav.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        if (state.speedDials.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text("Speed Dial (Long-press keypad)", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.speedDials, key = { it.digit }) { sd ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.clickable {
                            viewModel.callContact(sd.number, sd.name, sd.preferredTransport, sd.preferredSipAccountId)
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("#${sd.digit}", fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily)
                            Spacer(Modifier.width(6.dp))
                            Text(sd.name, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (state.contacts.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(48.dp), tint = TealPulse)
                Spacer(Modifier.height(8.dp))
                Text("No contacts loaded", style = MaterialTheme.typography.titleMedium)
                Text("Grant Contacts permission, add a contact, or refresh", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showAddNewContactDialog = true }) { Text("+ Add Contact") }
                    OutlinedButton(onClick = { viewModel.loadContacts() }) { Text("Refresh Contacts") }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.contacts, key = { it.id }) { contact ->
                    val primaryNum = contact.phoneNumbers.firstOrNull().orEmpty()
                    var showRoutePicker by remember { mutableStateOf(false) }
                    val swipeState = rememberSwipeToDismissBoxState(
                        confirmValueChange = { value ->
                            if (primaryNum.isBlank()) return@rememberSwipeToDismissBoxState false
                            when (value) {
                                SwipeToDismissBoxValue.StartToEnd -> {
                                    viewModel.callContact(
                                        primaryNum,
                                        contact.name,
                                        state.defaultTransport,
                                        state.defaultSipAccountId
                                    )
                                    false
                                }
                                SwipeToDismissBoxValue.EndToStart -> {
                                    onOpenChat(primaryNum)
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
                                else -> androidx.compose.ui.graphics.Color.Transparent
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
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, TealPulse.copy(alpha = 0.25f)),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = primaryNum.isNotBlank()) { showRoutePicker = true }
                        ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(TealPulse.copy(alpha = 0.16f))
                            ) {
                                Text(contact.name.take(1).uppercase(), fontWeight = FontWeight.Bold, color = TealPulse)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(contact.name, style = MaterialTheme.typography.titleMedium)
                                    if (contact.isStarred) {
                                        Spacer(Modifier.width(5.dp))
                                        Icon(Icons.Default.Star, contentDescription = "Favorite", tint = AmberSim2, modifier = Modifier.size(14.dp))
                                    }
                                }
                                Text(
                                    primaryNum.ifBlank { "No phone number" },
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (primaryNum.isNotBlank()) {
                                IconButton(onClick = { speedDialTarget = contact }) {
                                    Icon(Icons.Default.Speed, contentDescription = "Assign speed dial")
                                }
                                IconButton(onClick = { onOpenChat(primaryNum) }) {
                                    Icon(Icons.AutoMirrored.Filled.Message, contentDescription = "Message", tint = CobaltSignal)
                                }
                                Box {
                                    IconButton(onClick = {
                                        viewModel.callContact(
                                            primaryNum,
                                            contact.name,
                                            state.defaultTransport,
                                            state.defaultSipAccountId
                                        )
                                    }) {
                                        Icon(
                                            Icons.Default.Call,
                                            contentDescription = "Call ${contact.name}",
                                            tint = TealPulse
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showRoutePicker,
                                        onDismissRequest = { showRoutePicker = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Call via SIM 1") },
                                            onClick = {
                                                showRoutePicker = false
                                                viewModel.callContact(primaryNum, contact.name, CallTransport.SIM_1)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Call via SIM 2") },
                                            onClick = {
                                                showRoutePicker = false
                                                viewModel.callContact(primaryNum, contact.name, CallTransport.SIM_2)
                                            }
                                        )
                                        state.sipAccounts.filter { it.enabled }.forEach { sip ->
                                            DropdownMenuItem(
                                                text = { Text("Call via SIP: ${sip.displayName}") },
                                                onClick = {
                                                    showRoutePicker = false
                                                    viewModel.callContact(primaryNum, contact.name, CallTransport.SIP, sip.id)
                                                }
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text("WhatsApp Direct Chat", color = EmeraldRegistered, fontWeight = FontWeight.SemiBold) },
                                            onClick = {
                                                showRoutePicker = false
                                                IncomingCallAlertHelper.openWhatsAppDirect(context, primaryNum)
                                            }
                                        )
                                        DropdownMenuItem(
                                            leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null, tint = TealPulse) },
                                            text = { Text("Copy Number", fontWeight = FontWeight.SemiBold) },
                                            onClick = {
                                                showRoutePicker = false
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("Phone Number", primaryNum))
                                                Toast.makeText(context, "Copied: $primaryNum", Toast.LENGTH_SHORT).show()
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }
                }
            }
        }
    }

    speedDialTarget?.let { target ->
        var selectedDigit by remember { mutableStateOf(2) }
        var selectedRoute by remember { mutableStateOf(CallTransport.SIM_1) }
        val num = target.phoneNumbers.firstOrNull().orEmpty()
        AlertDialog(
            onDismissRequest = { speedDialTarget = null },
            title = { Text("Assign Speed Dial: ${target.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Pick keypad digit (2–9):")
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (2..9).forEach { d ->
                            Surface(
                                shape = CircleShape,
                                color = if (selectedDigit == d) TealPulse else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clickable { selectedDigit = d }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text("$d", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(CallTransport.SIM_1 to CobaltSignal, CallTransport.SIM_2 to AmberSim2, CallTransport.SIP to TealPulse).forEach { (tr, col) ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selectedRoute == tr) col.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.clickable { selectedRoute = tr }
                            ) {
                                Text(tr.name, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.assignSpeedDial(selectedDigit, target.name, num, selectedRoute, state.sipAccounts.firstOrNull()?.id)
                    speedDialTarget = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { speedDialTarget = null }) { Text("Cancel") }
            }
        )
    }

    if (showBlocklistDialog) {
        var newBlockNum by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showBlocklistDialog = false },
            title = { Text("Truecaller Spam Shield & Blocklist") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto-Block High-Risk Spam Calls", fontWeight = FontWeight.SemiBold)
                        androidx.compose.material3.Switch(
                            checked = state.autoBlockSpamEnabled,
                            onCheckedChange = { viewModel.setAutoBlockSpam(it) }
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newBlockNum,
                            onValueChange = { newBlockNum = it },
                            label = { Text("Add spam number") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(6.dp))
                        TextButton(onClick = {
                            if (newBlockNum.isNotBlank()) {
                                viewModel.blockNumber(newBlockNum.trim(), "Manual spam block")
                                newBlockNum = ""
                            }
                        }) { Text("Block") }
                    }
                    state.blockedNumbers.forEach { b ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(b.number, fontFamily = JetBrainsMonoFamily)
                                Text(b.reason, style = MaterialTheme.typography.bodyMedium)
                            }
                            IconButton(onClick = { viewModel.unblockNumber(b.number) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Unblock")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBlocklistDialog = false }) { Text("Close") }
            }
        )
    }

    if (showAddCallerIdDialog) {
        var number by remember { mutableStateOf(state.query.takeIf { it.any { c -> c.isDigit() } } ?: "") }
        var name by remember { mutableStateOf("") }
        var category by remember { mutableStateOf(com.example.domain.model.CallerIdCategory.VERIFIED) }
        var isSpam by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showAddCallerIdDialog = false },
            title = { Text("Tag Number in Truecaller Directory") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = number,
                        onValueChange = { number = it },
                        label = { Text("Phone or SIP Number") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Caller / Business Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(com.example.domain.model.CallerIdCategory.entries) { cat ->
                            androidx.compose.material3.FilterChip(
                                selected = category == cat,
                                onClick = {
                                    category = cat
                                    isSpam = cat == com.example.domain.model.CallerIdCategory.SPAM ||
                                        cat == com.example.domain.model.CallerIdCategory.SCAM_FRAUD ||
                                        cat == com.example.domain.model.CallerIdCategory.TELEMARKETING
                                },
                                label = { Text(cat.label) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (number.isNotBlank()) {
                        viewModel.saveCallerIdTag(number.trim(), name.trim(), category, isSpam, isSpam)
                        showAddCallerIdDialog = false
                    }
                }) { Text("Save to Directory") }
            },
            dismissButton = {
                TextButton(onClick = { showAddCallerIdDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddNewContactDialog) {
        var newName by remember { mutableStateOf("") }
        var newPhone by remember { mutableStateOf(state.query.takeIf { it.any { c -> c.isDigit() } } ?: "") }
        AlertDialog(
            onDismissRequest = { showAddNewContactDialog = false },
            title = { Text("Add New Contact") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Contact Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newPhone,
                        onValueChange = { newPhone = it },
                        label = { Text("Phone or AmarIP SIP Number") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cleanNum = newPhone.trim()
                    val cleanName = newName.trim().ifBlank { cleanNum }
                    if (cleanNum.isNotBlank()) {
                        // Save in Truecaller Directory immediately & launch system Contact insert
                        viewModel.saveCallerIdTag(
                            number = cleanNum,
                            name = cleanName,
                            category = com.example.domain.model.CallerIdCategory.PERSONAL,
                            isSpam = false,
                            alsoBlock = false
                        )
                        runCatching {
                            val intent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
                                type = ContactsContract.RawContacts.CONTENT_TYPE
                                putExtra(ContactsContract.Intents.Insert.NAME, cleanName)
                                putExtra(ContactsContract.Intents.Insert.PHONE, cleanNum)
                            }
                            context.startActivity(intent)
                        }
                        showAddNewContactDialog = false
                    }
                }) { Text("Save Contact") }
            },
            dismissButton = {
                TextButton(onClick = { showAddNewContactDialog = false }) { Text("Cancel") }
            }
        )
    }
}
