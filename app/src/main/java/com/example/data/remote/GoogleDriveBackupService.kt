package com.example.data.remote

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.data.local.dao.BlockedNumberDao
import com.example.data.local.dao.CallLogDao
import com.example.data.local.dao.MessageDao
import com.example.data.local.dao.RoutingRuleDao
import com.example.data.local.dao.SipAccountDao
import com.example.data.local.entity.BlockedNumberEntity
import com.example.data.local.entity.CallLogEntity
import com.example.data.local.entity.MessageEntity
import com.example.data.local.entity.RoutingRuleEntity
import com.example.data.local.entity.SipAccountEntity
import com.example.data.local.prefs.AppPreferences
import com.example.data.local.prefs.CallerNotesStore
import com.example.data.local.security.SecureStorageManager
import com.example.domain.model.BackupProgressState
import com.example.domain.model.CallDirection
import com.example.domain.model.CallTransport
import com.example.domain.model.MessageChannel
import com.example.domain.model.MessageDeliveryStatus
import com.example.domain.model.SipTransport
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

@Serializable
data class BackupPayload(
    val schemaVersion: Int = 1,
    val createdAtMillis: Long,
    val callLogs: List<BackupCallLog> = emptyList(),
    val messages: List<BackupMessage> = emptyList(),
    val sipAccounts: List<BackupSipAccount> = emptyList(),
    val routingRules: List<BackupRoutingRule> = emptyList(),
    val blockedNumbers: List<BackupBlockedNumber> = emptyList(),
    val vaultRecordings: List<BackupVaultMeta> = emptyList(),
    val stickyNotes: Map<String, String> = emptyMap()
)

@Serializable
data class BackupCallLog(
    val number: String,
    val contactName: String?,
    val direction: String,
    val transport: String,
    val simSlotIndex: Int?,
    val carrierOrAccountLabel: String,
    val timestampMillis: Long,
    val durationSeconds: Long,
    val isSpam: Boolean
)

@Serializable
data class BackupMessage(
    val threadAddress: String,
    val contactName: String?,
    val body: String,
    val isOutgoing: Boolean,
    val channel: String,
    val timestampMillis: Long,
    val deliveryStatus: String
)

@Serializable
data class BackupSipAccount(
    val displayName: String,
    val username: String,
    val domain: String,
    val port: Int,
    val transport: String,
    val enabled: Boolean,
    val balanceApiUrl: String,
    val lowBalanceThreshold: Double,
    val encryptedPassword: String
)

@Serializable
data class BackupRoutingRule(
    val prefix: String,
    val targetTransport: String,
    val label: String,
    val enabled: Boolean
)

@Serializable
data class BackupBlockedNumber(
    val number: String,
    val reason: String,
    val isSpamReported: Boolean,
    val addedAtMillis: Long
)

@Serializable
data class BackupVaultMeta(
    val phoneNumber: String,
    val contactName: String?,
    val transport: String,
    val carrierOrAccountLabel: String,
    val timestampMillis: Long,
    val durationSeconds: Long,
    val encryptedFileName: String,
    val fileSizeBytes: Long,
    val notes: String,
    val tagsCsv: String,
    val waveformCsv: String
)

@Singleton
class GoogleDriveBackupService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val secureStorage: SecureStorageManager,
    private val appPreferences: AppPreferences,
    private val callLogDao: CallLogDao,
    private val messageDao: MessageDao,
    private val sipAccountDao: SipAccountDao,
    private val routingRuleDao: RoutingRuleDao,
    private val blockedNumberDao: BlockedNumberDao,
    private val callerNotesStore: CallerNotesStore
) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

    private val _progressState = MutableStateFlow(BackupProgressState())
    val progressState: StateFlow<BackupProgressState> = _progressState.asStateFlow()

    suspend fun exportBackupToUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        _progressState.value = _progressState.value.copy(
            isRunning = true,
            isRestore = false,
            progress = 0.25f,
            statusMessage = "Collecting Call Logs, Messages, SIP & Notes...",
            errorMessage = null
        )
        try {
            val sipAccounts = sipAccountDao.getAllAccountsOnce()
            val payload = BackupPayload(
                createdAtMillis = System.currentTimeMillis(),
                callLogs = callLogDao.getAllCallLogsOnce().map {
                    BackupCallLog(
                        it.number, it.contactName, it.direction.name, it.transport.name,
                        it.simSlotIndex, it.carrierOrAccountLabel, it.timestampMillis, it.durationSeconds, it.isSpam
                    )
                },
                messages = messageDao.getAllMessagesOnce().map {
                    BackupMessage(
                        it.threadAddress, it.contactName, it.body, it.isOutgoing,
                        it.channel.name, it.timestampMillis, it.deliveryStatus.name
                    )
                },
                sipAccounts = sipAccounts.map {
                    BackupSipAccount(
                        it.displayName, it.username, it.domain, it.port, it.transport.name,
                        it.enabled, it.balanceApiUrl, it.lowBalanceThreshold,
                        secureStorage.getSipPassword(it.id)
                    )
                },
                routingRules = routingRuleDao.getAllRulesOnce().map {
                    BackupRoutingRule(it.prefix, it.targetTransport.name, it.label, it.enabled)
                },
                blockedNumbers = blockedNumberDao.getAllBlockedOnce().map {
                    BackupBlockedNumber(it.number, it.reason, it.isSpamReported, it.addedAtMillis)
                },
                stickyNotes = callerNotesStore.notesMap.value
            )

            _progressState.value = _progressState.value.copy(progress = 0.70f, statusMessage = "Writing backup file...")
            val raw = json.encodeToString(payload)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(raw.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: return@withContext failBackup("Could not open target file for writing")

            val now = System.currentTimeMillis()
            appPreferences.setLastBackupMillis(now)
            val summary = "Backup saved (${payload.callLogs.size} calls, ${payload.messages.size} msgs, ${payload.sipAccounts.size} SIP, ${payload.stickyNotes.size} notes)"
            _progressState.value = _progressState.value.copy(
                isRunning = false,
                progress = 1f,
                statusMessage = summary,
                lastBackupMillis = now,
                errorMessage = null
            )
            Result.success(summary)
        } catch (e: Exception) {
            Log.e(TAG, "Local backup failed", e)
            failBackup(e.localizedMessage ?: "Failed to export backup")
        }
    }

    suspend fun importBackupFromUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        _progressState.value = _progressState.value.copy(
            isRunning = true,
            isRestore = true,
            progress = 0.20f,
            statusMessage = "Reading backup file...",
            errorMessage = null
        )
        try {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: return@withContext failBackup("Could not read selected backup file")
            val payload = json.decodeFromString<BackupPayload>(raw)

            _progressState.value = _progressState.value.copy(progress = 0.60f, statusMessage = "Merging logs, SIP, blocklist & notes...")

            val existingCalls = callLogDao.getAllCallLogsOnce()
            val newCalls = payload.callLogs.filter { incoming ->
                val normNum = incoming.number.replace(Regex("[^+0-9]"), "")
                existingCalls.none { ex ->
                    abs(ex.timestampMillis - incoming.timestampMillis) <= 5_000L &&
                        ex.number.replace(Regex("[^+0-9]"), "") == normNum
                }
            }.map {
                CallLogEntity(
                    number = it.number,
                    contactName = it.contactName,
                    direction = runCatching { CallDirection.valueOf(it.direction) }.getOrDefault(CallDirection.INCOMING),
                    transport = runCatching { CallTransport.valueOf(it.transport) }.getOrDefault(CallTransport.SIM_1),
                    simSlotIndex = it.simSlotIndex,
                    carrierOrAccountLabel = it.carrierOrAccountLabel,
                    timestampMillis = it.timestampMillis,
                    durationSeconds = it.durationSeconds,
                    isSpam = it.isSpam
                )
            }
            if (newCalls.isNotEmpty()) callLogDao.insertAll(newCalls)

            val existingMsgKeys = messageDao.getAllMessagesOnce()
                .map { "${it.threadAddress}_${it.timestampMillis}_${it.body.hashCode()}" }
                .toHashSet()
            val newMsgs = payload.messages.filter { msg ->
                !existingMsgKeys.contains("${msg.threadAddress}_${msg.timestampMillis}_${msg.body.hashCode()}")
            }.map {
                MessageEntity(
                    threadAddress = it.threadAddress,
                    contactName = it.contactName,
                    body = it.body,
                    isOutgoing = it.isOutgoing,
                    channel = runCatching { MessageChannel.valueOf(it.channel) }.getOrDefault(MessageChannel.SMS_SIM_1),
                    timestampMillis = it.timestampMillis,
                    deliveryStatus = runCatching { MessageDeliveryStatus.valueOf(it.deliveryStatus) }.getOrDefault(MessageDeliveryStatus.RECEIVED)
                )
            }
            if (newMsgs.isNotEmpty()) messageDao.insertAll(newMsgs)

            val existingSip = sipAccountDao.getAllAccountsOnce()
            var restoredSipCount = 0
            payload.sipAccounts.forEach { acc ->
                val matched = existingSip.firstOrNull {
                    it.username.equals(acc.username, ignoreCase = true) &&
                        it.domain.equals(acc.domain, ignoreCase = true) &&
                        it.port == acc.port
                }
                val newId = sipAccountDao.upsertAccount(
                    SipAccountEntity(
                        id = matched?.id ?: 0L,
                        displayName = acc.displayName,
                        username = acc.username,
                        domain = acc.domain,
                        port = acc.port,
                        transport = runCatching { SipTransport.valueOf(acc.transport) }.getOrDefault(SipTransport.UDP),
                        enabled = acc.enabled,
                        balanceApiUrl = acc.balanceApiUrl,
                        lowBalanceThreshold = acc.lowBalanceThreshold
                    )
                )
                if (acc.encryptedPassword.isNotBlank()) {
                    secureStorage.saveSipPassword(newId, acc.encryptedPassword)
                }
                restoredSipCount++
            }

            val existingRules = routingRuleDao.getAllRulesOnce()
            payload.routingRules.forEach { rule ->
                val transport = runCatching { CallTransport.valueOf(rule.targetTransport) }.getOrDefault(CallTransport.SIM_1)
                val matched = existingRules.firstOrNull {
                    it.prefix == rule.prefix && it.targetTransport == transport
                }
                routingRuleDao.upsertRule(
                    RoutingRuleEntity(
                        id = matched?.id ?: 0L,
                        prefix = rule.prefix,
                        targetTransport = transport,
                        label = rule.label,
                        enabled = rule.enabled
                    )
                )
            }
            payload.blockedNumbers.forEach { blocked ->
                blockedNumberDao.blockNumber(
                    BlockedNumberEntity(blocked.number, blocked.reason, blocked.isSpamReported, blocked.addedAtMillis)
                )
            }
            payload.stickyNotes.forEach { (num, note) ->
                callerNotesStore.saveNote(num, note)
            }

            val summary = "Restored ${newCalls.size} new calls, ${newMsgs.size} new msgs, $restoredSipCount SIP & ${payload.stickyNotes.size} notes"
            _progressState.value = _progressState.value.copy(
                isRunning = false,
                progress = 1f,
                statusMessage = summary,
                errorMessage = null
            )
            Result.success(summary)
        } catch (e: Exception) {
            Log.e(TAG, "Local restore failed", e)
            failBackup(e.localizedMessage ?: "Invalid or unreadable backup file")
        }
    }

    private fun failBackup(message: String): Result<String> {
        _progressState.value = _progressState.value.copy(
            isRunning = false,
            progress = 0f,
            statusMessage = "Error",
            errorMessage = message
        )
        return Result.failure(IllegalStateException(message))
    }

    companion object {
        private const val TAG = "LocalBackupService"
    }
}
