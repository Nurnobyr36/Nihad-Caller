package com.example.data.remote

import android.content.Context
import android.util.Log
import com.example.data.local.dao.BlockedNumberDao
import com.example.data.local.dao.CallLogDao
import com.example.data.local.dao.MessageDao
import com.example.data.local.dao.RoutingRuleDao
import com.example.data.local.dao.SipAccountDao
import com.example.data.local.dao.VaultRecordingDao
import com.example.data.local.entity.BlockedNumberEntity
import com.example.data.local.entity.CallLogEntity
import com.example.data.local.entity.MessageEntity
import com.example.data.local.entity.RoutingRuleEntity
import com.example.data.local.entity.SipAccountEntity
import com.example.data.local.entity.VaultRecordingEntity
import com.example.data.local.prefs.AppPreferences
import com.example.data.local.security.SecureStorageManager
import com.example.domain.model.BackupProgressState
import com.example.domain.model.CallDirection
import com.example.domain.model.CallTransport
import com.example.domain.model.MessageChannel
import com.example.domain.model.MessageDeliveryStatus
import com.example.domain.model.SipTransport
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

@Serializable
data class BackupPayload(
    val schemaVersion: Int = 1,
    val createdAtMillis: Long,
    val callLogs: List<BackupCallLog> = emptyList(),
    val messages: List<BackupMessage> = emptyList(),
    val sipAccounts: List<BackupSipAccount> = emptyList(),
    val routingRules: List<BackupRoutingRule> = emptyList(),
    val blockedNumbers: List<BackupBlockedNumber> = emptyList(),
    val vaultRecordings: List<BackupVaultMeta> = emptyList()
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
    private val driveApi: GoogleDriveApi,
    private val secureStorage: SecureStorageManager,
    private val appPreferences: AppPreferences,
    private val callLogDao: CallLogDao,
    private val messageDao: MessageDao,
    private val sipAccountDao: SipAccountDao,
    private val routingRuleDao: RoutingRuleDao,
    private val blockedNumberDao: BlockedNumberDao,
    private val vaultRecordingDao: VaultRecordingDao
) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

    private val _progressState = MutableStateFlow(
        BackupProgressState(
            signedInEmail = secureStorage.getDriveEmail(),
            driveFolderId = secureStorage.getDriveFolderId()
        )
    )
    val progressState: StateFlow<BackupProgressState> = _progressState.asStateFlow()

    fun updateSignedInAccount(email: String?) {
        secureStorage.saveDriveAccount(email, secureStorage.getDriveFolderId())
        _progressState.value = _progressState.value.copy(signedInEmail = email, errorMessage = null)
    }

    suspend fun getCachedDriveAccessToken(): String? = suspendCancellableCoroutine { cont ->
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
            .build()
        Identity.getAuthorizationClient(context)
            .authorize(request)
            .addOnSuccessListener { result ->
                if (!result.hasResolution() && !result.accessToken.isNullOrBlank()) {
                    cont.resume(result.accessToken)
                } else {
                    cont.resume(null)
                }
            }
            .addOnFailureListener {
                cont.resume(null)
            }
    }

    suspend fun runFullBackup(accessTokenOverride: String? = null): Result<String> = withContext(Dispatchers.IO) {
        _progressState.value = _progressState.value.copy(
            isRunning = true,
            isRestore = false,
            progress = 0.05f,
            statusMessage = "Authorizing Google Drive...",
            errorMessage = null
        )

        try {
            val token = accessTokenOverride ?: getCachedDriveAccessToken()
                ?: return@withContext failBackup("Sign in and authorize Google Drive access first")

            val bearer = "Bearer $token"
            _progressState.value = _progressState.value.copy(progress = 0.15f, statusMessage = "Locating '$BACKUP_FOLDER_NAME' folder...")
            val folderId = getOrCreateBackupFolder(bearer)
            secureStorage.saveDriveAccount(_progressState.value.signedInEmail, folderId)

            _progressState.value = _progressState.value.copy(progress = 0.30f, statusMessage = "Exporting Call Logs, Messages & SIP configs...")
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
                vaultRecordings = vaultRecordingDao.getAllRecordingsOnce().map {
                    BackupVaultMeta(
                        it.phoneNumber, it.contactName, it.transport.name, it.carrierOrAccountLabel,
                        it.timestampMillis, it.durationSeconds, it.encryptedFileName, it.fileSizeBytes,
                        it.notes, it.tagsCsv, it.waveformCsv
                    )
                }
            )

            _progressState.value = _progressState.value.copy(progress = 0.50f, statusMessage = "Uploading backup manifest...")
            val manifestFile = File(context.cacheDir, BACKUP_MANIFEST_FILE)
            manifestFile.writeText(json.encodeToString(payload))
            uploadFileToFolder(bearer, folderId, manifestFile, "application/json")
            manifestFile.delete()

            val vaultFiles = payload.vaultRecordings
            if (vaultFiles.isNotEmpty()) {
                vaultFiles.forEachIndexed { index, meta ->
                    val encFile = secureStorage.getEncryptedFile(meta.encryptedFileName)
                    if (encFile.exists()) {
                        val stepProgress = 0.55f + (0.40f * (index + 1) / vaultFiles.size.toFloat())
                        _progressState.value = _progressState.value.copy(
                            progress = stepProgress,
                            statusMessage = "Backing up encrypted recording ${index + 1}/${vaultFiles.size}..."
                        )
                        uploadFileToFolder(bearer, folderId, encFile, "application/octet-stream")
                    }
                }
            }

            val now = System.currentTimeMillis()
            appPreferences.setLastBackupMillis(now)
            _progressState.value = _progressState.value.copy(
                isRunning = false,
                progress = 1f,
                statusMessage = "Backup completed (${payload.callLogs.size} calls, ${payload.messages.size} msgs, ${vaultFiles.size} recordings)",
                lastBackupMillis = now,
                driveFolderId = folderId
            )
            Result.success("Backup completed")
        } catch (e: Exception) {
            Log.e(TAG, "Backup failed", e)
            failBackup(e.localizedMessage ?: "Google Drive backup failed")
        }
    }

    suspend fun runFullRestore(accessTokenOverride: String? = null): Result<String> = withContext(Dispatchers.IO) {
        _progressState.value = _progressState.value.copy(
            isRunning = true,
            isRestore = true,
            progress = 0.05f,
            statusMessage = "Authorizing Google Drive...",
            errorMessage = null
        )

        try {
            val token = accessTokenOverride ?: getCachedDriveAccessToken()
                ?: return@withContext failBackup("Sign in and authorize Google Drive access first")

            val bearer = "Bearer $token"
            val folderId = getOrCreateBackupFolder(bearer)
            _progressState.value = _progressState.value.copy(progress = 0.20f, statusMessage = "Searching for backup manifest...")

            val listResp = driveApi.listFiles(
                bearer,
                "'$folderId' in parents and trashed = false"
            )
            val files = listResp.body()?.files.orEmpty()
            val manifestDto = files.firstOrNull { it.name == BACKUP_MANIFEST_FILE }
                ?: return@withContext failBackup("No backup manifest found in '$BACKUP_FOLDER_NAME'")

            _progressState.value = _progressState.value.copy(progress = 0.35f, statusMessage = "Downloading backup manifest...")
            val rawJson = driveApi.downloadFile(bearer, manifestDto.id).body()?.string()
                ?: return@withContext failBackup("Empty backup manifest")
            val payload = json.decodeFromString<BackupPayload>(rawJson)

            _progressState.value = _progressState.value.copy(progress = 0.55f, statusMessage = "Restoring logs, messages, SIP & blocklist...")
            callLogDao.insertAll(payload.callLogs.map {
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
            })

            messageDao.insertAll(payload.messages.map {
                MessageEntity(
                    threadAddress = it.threadAddress,
                    contactName = it.contactName,
                    body = it.body,
                    isOutgoing = it.isOutgoing,
                    channel = runCatching { MessageChannel.valueOf(it.channel) }.getOrDefault(MessageChannel.SMS_SIM_1),
                    timestampMillis = it.timestampMillis,
                    deliveryStatus = runCatching { MessageDeliveryStatus.valueOf(it.deliveryStatus) }.getOrDefault(MessageDeliveryStatus.RECEIVED)
                )
            })

            payload.sipAccounts.forEach { acc ->
                val newId = sipAccountDao.upsertAccount(
                    SipAccountEntity(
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
                secureStorage.saveSipPassword(newId, acc.encryptedPassword)
            }

            payload.routingRules.forEach { rule ->
                routingRuleDao.upsertRule(
                    RoutingRuleEntity(
                        prefix = rule.prefix,
                        targetTransport = runCatching { CallTransport.valueOf(rule.targetTransport) }.getOrDefault(CallTransport.SIM_1),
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

            payload.vaultRecordings.forEachIndexed { idx, meta ->
                val remoteRec = files.firstOrNull { it.name == meta.encryptedFileName }
                if (remoteRec != null) {
                    val step = 0.60f + (0.35f * (idx + 1) / payload.vaultRecordings.size.coerceAtLeast(1))
                    _progressState.value = _progressState.value.copy(
                        progress = step,
                        statusMessage = "Restoring encrypted recording ${idx + 1}/${payload.vaultRecordings.size}..."
                    )
                    val bytes = driveApi.downloadFile(bearer, remoteRec.id).body()?.bytes()
                    if (bytes != null) {
                        secureStorage.getEncryptedFile(meta.encryptedFileName).writeBytes(bytes)
                        vaultRecordingDao.insertRecording(
                            VaultRecordingEntity(
                                phoneNumber = meta.phoneNumber,
                                contactName = meta.contactName,
                                transport = runCatching { CallTransport.valueOf(meta.transport) }.getOrDefault(CallTransport.SIP),
                                carrierOrAccountLabel = meta.carrierOrAccountLabel,
                                timestampMillis = meta.timestampMillis,
                                durationSeconds = meta.durationSeconds,
                                encryptedFileName = meta.encryptedFileName,
                                fileSizeBytes = meta.fileSizeBytes,
                                notes = meta.notes,
                                tagsCsv = meta.tagsCsv,
                                waveformCsv = meta.waveformCsv
                            )
                        )
                    }
                }
            }

            _progressState.value = _progressState.value.copy(
                isRunning = false,
                progress = 1f,
                statusMessage = "Restore completed (${payload.callLogs.size} calls, ${payload.messages.size} msgs)"
            )
            Result.success("Restore completed")
        } catch (e: Exception) {
            Log.e(TAG, "Restore failed", e)
            failBackup(e.localizedMessage ?: "Restore failed")
        }
    }

    private suspend fun getOrCreateBackupFolder(bearer: String): String {
        val query = "name = '$BACKUP_FOLDER_NAME' and mimeType = 'application/vnd.google-apps.folder' and trashed = false"
        val existing = driveApi.listFiles(bearer, query).body()?.files?.firstOrNull()
        if (existing != null) return existing.id

        val created = driveApi.createMetadataFile(
            bearer,
            DriveCreateFileMetadata(
                name = BACKUP_FOLDER_NAME,
                mimeType = "application/vnd.google-apps.folder"
            )
        )
        return created.body()?.id ?: throw IllegalStateException("Could not create Drive backup folder")
    }

    private suspend fun uploadFileToFolder(
        bearer: String,
        folderId: String,
        file: File,
        mimeType: String
    ) {
        val metaJson = """{"name":"${file.name}","parents":["$folderId"]}"""
        val metaBody = metaJson.toRequestBody("application/json; charset=utf-8".toMediaType())
        val filePart = MultipartBody.Part.createFormData(
            "file",
            file.name,
            file.asRequestBody(mimeType.toMediaType())
        )
        val resp = driveApi.uploadMultipart(bearer, metaBody, filePart)
        if (!resp.isSuccessful) {
            throw IllegalStateException("Upload failed (${resp.code()}) for ${file.name}")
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
        private const val TAG = "GoogleDriveBackup"
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
        const val BACKUP_FOLDER_NAME = "Nihad Caller Backups"
        const val BACKUP_MANIFEST_FILE = "nihad_caller_backup_v1.json"
    }
}
