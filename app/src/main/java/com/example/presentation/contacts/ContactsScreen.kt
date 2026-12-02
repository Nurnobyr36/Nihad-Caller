package com.example.presentation.contacts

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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.CallTransport
import com.example.domain.model.ContactItem
import com.example.ui.theme.AmberSim2
import com.example.ui.theme.CobaltSignal
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.TealPulse

@Composable
fun ContactsScreen(
    onOpenChat: (String) -> Unit,
    viewModel: ContactsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showBlocklistDialog by remember { mutableStateOf(false) }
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
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = state.query,
                onValueChange = { viewModel.setQuery(it) },
                placeholder = { Text("Search contacts or T9...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("contacts_search_input")
            )
            OutlinedButton(
                onClick = { showBlocklistDialog = true },
                modifier = Modifier.testTag("open_blocklist_btn")
            ) {
                Icon(Icons.Default.Block, contentDescription = "Blocked numbers")
                Spacer(Modifier.width(4.dp))
                Text("${state.blockedNumbers.size}")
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
                Text("Grant Contacts permission or refresh to view device contacts", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { viewModel.loadContacts() }) { Text("Refresh Contacts") }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.contacts, key = { it.id }) { contact ->
                    val primaryNum = contact.phoneNumbers.firstOrNull().orEmpty()
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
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
                                Text(contact.name, style = MaterialTheme.typography.titleMedium)
                                Text(primaryNum, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodyMedium)
                            }
                            IconButton(onClick = { speedDialTarget = contact }) {
                                Icon(Icons.Default.Speed, contentDescription = "Assign speed dial")
                            }
                            IconButton(onClick = { onOpenChat(primaryNum) }) {
                                Icon(Icons.AutoMirrored.Filled.Message, contentDescription = "Message", tint = CobaltSignal)
                            }
                            IconButton(onClick = {
                                viewModel.callContact(primaryNum, contact.name, CallTransport.SIM_1)
                            }) {
                                Icon(Icons.Default.Call, contentDescription = "Call SIM 1", tint = TealPulse)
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
            title = { Text("Blocked & Spam Numbers") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newBlockNum,
                            onValueChange = { newBlockNum = it },
                            label = { Text("Add number") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(6.dp))
                        TextButton(onClick = {
                            if (newBlockNum.isNotBlank()) {
                                viewModel.blockNumber(newBlockNum.trim(), "Manual block")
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
}
