package com.example.presentation.dialer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AmberSim2
import com.example.ui.theme.CobaltSignal
import com.example.ui.theme.CrimsonRecord
import com.example.ui.theme.EmeraldRegistered
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.TealPulse

import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.draw.clip
import com.example.domain.model.CallLogItem
import com.example.domain.model.CallTransport

private data class UssdShortcut(
    val title: String,
    val code: String,
    val accent: Color
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartToolsDialog(
    initialNumber: String,
    initialNote: String,
    callLogs: List<CallLogItem> = emptyList(),
    onDismiss: () -> Unit,
    onDialUssd: (String) -> Unit,
    onScheduleFakeCall: (name: String, number: String, delaySeconds: Int) -> Unit,
    onSaveStickyNote: (number: String, note: String) -> Unit,
    onScheduleReminder: (number: String, note: String, delayMinutes: Long) -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) } // 0 = BD USSD, 1 = Fake Call, 2 = Note, 3 = Stats
    var fakeName by remember { mutableStateOf("Office Boss") }
    var fakeNumber by remember { mutableStateOf("+8801711000999") }
    var reminderNumber by remember { mutableStateOf(initialNumber) }
    var reminderNote by remember { mutableStateOf(initialNote) }

    val ussdItems = remember {
        listOf(
            UssdShortcut("GP Balance", "*566#", CobaltSignal),
            UssdShortcut("GP Internet", "*121*1*4#", CobaltSignal),
            UssdShortcut("GP My Num", "*2#", CobaltSignal),
            UssdShortcut("Robi/Airtel Bal", "*222#", CrimsonRecord),
            UssdShortcut("Robi/Airtel MB", "*3#", CrimsonRecord),
            UssdShortcut("BL Balance", "*124#", AmberSim2),
            UssdShortcut("BL Internet", "*5000*500#", AmberSim2),
            UssdShortcut("BL My Num", "*511#", AmberSim2),
            UssdShortcut("Teletalk Bal", "*152#", EmeraldRegistered),
            UssdShortcut("Emergency BD", "999", CrimsonRecord),
            UssdShortcut("Health Line", "16263", TealPulse),
            UssdShortcut("Govt Info", "333", TealPulse),
            UssdShortcut("Helpline 109", "109", TealPulse)
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Smart Tools & BD USSD", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                        label = { Text("BD USSD") }
                    )
                    FilterChip(
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        label = { Text("Fake Call") }
                    )
                    FilterChip(
                        selected = activeTab == 2,
                        onClick = { activeTab = 2 },
                        label = { Text("Note/Remind") }
                    )
                    FilterChip(
                        selected = activeTab == 3,
                        onClick = { activeTab = 3 },
                        label = { Text("Call Stats") }
                    )
                }

                when (activeTab) {
                    0 -> {
                        Text(
                            "One-tap Bangladesh Operator USSD & Emergency Dial:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ussdItems.forEach { item ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = item.accent.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, item.accent.copy(alpha = 0.45f)),
                                    modifier = Modifier.clickable {
                                        onDialUssd(item.code)
                                        onDismiss()
                                    }
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                        Text(item.title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = item.accent)
                                        Text(item.code, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        Text(
                            "Schedule a realistic incoming call with ringtone, flash & voice announcer:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = fakeName,
                            onValueChange = { fakeName = it },
                            label = { Text("Fake Caller Name") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = fakeNumber,
                            onValueChange = { fakeNumber = it },
                            label = { Text("Fake Caller Number") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Trigger after:", style = MaterialTheme.typography.labelLarge)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(5 to "5 sec", 15 to "15 sec", 30 to "30 sec", 60 to "1 min").forEach { (sec, label) ->
                                Button(
                                    onClick = {
                                        onScheduleFakeCall(fakeName, fakeNumber, sec)
                                        onDismiss()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = TealPulse)
                                ) {
                                    Text(label, color = Color.Black, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    2 -> {
                        Text(
                            "Save a Sticky Note (pops up during calls) or set a Callback Reminder notification:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = reminderNumber,
                            onValueChange = { reminderNumber = it },
                            label = { Text("Phone or AmarIP Number") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = reminderNote,
                            onValueChange = { reminderNote = it },
                            label = { Text("Sticky Note / Reminder Text") },
                            placeholder = { Text("e.g. Confirm parcel payment / Call back about rent") },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = {
                                if (reminderNumber.isNotBlank()) {
                                    onSaveStickyNote(reminderNumber.trim(), reminderNote.trim())
                                    onDismiss()
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Save Sticky Note for Number")
                        }
                        Spacer(Modifier.height(2.dp))
                        Text("Schedule Callback Reminder in:", style = MaterialTheme.typography.labelLarge)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(5L to "5 min", 15L to "15 min", 30L to "30 min", 60L to "1 hr").forEach { (min, label) ->
                                Button(
                                    onClick = {
                                        if (reminderNumber.isNotBlank()) {
                                            if (reminderNote.isNotBlank()) {
                                                onSaveStickyNote(reminderNumber.trim(), reminderNote.trim())
                                            }
                                            onScheduleReminder(reminderNumber.trim(), reminderNote.trim(), min)
                                            onDismiss()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AmberSim2)
                                ) {
                                    Text(label, color = Color.Black, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    3 -> {
                        val stats = remember(callLogs) {
                            val now = System.currentTimeMillis()
                            val dayAgo = now - 86_400_000L
                            val monthAgo = now - 30L * 86_400_000L
                            val recentMonth = callLogs.filter { it.timestampMillis >= monthAgo }
                            val todayCount = callLogs.count { it.timestampMillis >= dayAgo }
                            val sim1Sec = recentMonth.filter { it.transport == CallTransport.SIM_1 }.sumOf { it.durationSeconds }
                            val sim2Sec = recentMonth.filter { it.transport == CallTransport.SIM_2 }.sumOf { it.durationSeconds }
                            val sipSec = recentMonth.filter { it.transport == CallTransport.SIP }.sumOf { it.durationSeconds }
                            val totalSec = (sim1Sec + sim2Sec + sipSec).coerceAtLeast(1L)
                            val topCallers = recentMonth
                                .groupBy { it.number }
                                .entries
                                .sortedByDescending { it.value.size }
                                .take(3)
                                .map { (num, list) ->
                                    val title = list.firstNotNullOfOrNull { it.contactName?.takeIf { n -> n.isNotBlank() } } ?: num
                                    Triple(title, list.size, list.sumOf { it.durationSeconds })
                                }
                            listOf(todayCount, recentMonth.size, sim1Sec, sim2Sec, sipSec, totalSec) to topCallers
                        }
                        val (counts, topCallers) = stats
                        val todayCount = (counts[0] as Int)
                        val monthCount = (counts[1] as Int)
                        val sim1Sec = (counts[2] as Long)
                        val sim2Sec = (counts[3] as Long)
                        val sipSec = (counts[4] as Long)
                        val totalSec = (counts[5] as Long)

                        Text(
                            "Last 30 Days Summary ($todayCount calls today · $monthCount total):",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        listOf(
                            Triple("SIM 1", sim1Sec, CobaltSignal),
                            Triple("SIM 2", sim2Sec, AmberSim2),
                            Triple("AmarIP / SIP", sipSec, TealPulse)
                        ).forEach { (label, secs, tint) ->
                            val ratio = (secs.toFloat() / totalSec.toFloat()).coerceIn(0f, 1f)
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = tint)
                                    Text("${secs / 60}m ${secs % 60}s", fontFamily = JetBrainsMonoFamily, fontSize = 11.sp)
                                }
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    color = tint,
                                    trackColor = tint.copy(alpha = 0.16f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                            }
                        }
                        if (topCallers.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text("Top Contacts (30d):", style = MaterialTheme.typography.labelLarge)
                            topCallers.forEach { (name, count, secs) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(name, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    Text("$count calls · ${secs / 60}m", fontFamily = JetBrainsMonoFamily, fontSize = 11.sp, color = TealPulse)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
