package com.example.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class AppThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    AMOLED_BLACK
}

@Serializable
enum class AppLanguage {
    EN,
    BN
}

enum class SmsCategoryFilter(val label: String) {
    ALL("All"),
    PERSONAL("Personal"),
    OTP("OTP"),
    PROMO("Promo")
}

@Serializable
enum class CallDirection {
    INCOMING,
    OUTGOING,
    MISSED,
    REJECTED,
    BLOCKED
}

@Serializable
enum class CallTransport {
    SIM_1,
    SIM_2,
    SIP
}

@Serializable
enum class SipTransport {
    UDP,
    TCP,
    TLS
}

@Serializable
enum class SipRegistrationStatus {
    DISABLED,
    CONNECTING,
    REGISTERED,
    FAILED
}

@Serializable
enum class MessageChannel {
    SMS_SIM_1,
    SMS_SIM_2,
    SIP_MESSAGE
}

@Serializable
enum class MessageDeliveryStatus {
    SENDING,
    SENT,
    DELIVERED,
    FAILED,
    RECEIVED
}

@Serializable
enum class RecordingRule {
    ALL_CALLS,
    UNKNOWN_ONLY,
    SPECIFIC_CONTACTS,
    SIP_ONLY,
    MANUAL_ONLY
}

enum class AudioRoute {
    EARPIECE,
    SPEAKER,
    BLUETOOTH
}

data class SimSlotInfo(
    val slotIndex: Int, // 0 = SIM 1, 1 = SIM 2
    val subscriptionId: Int,
    val carrierName: String,
    val displayName: String,
    val phoneNumber: String,
    val isActive: Boolean = true
)

data class SipBalanceInfo(
    val amountText: String,
    val numericAmount: Double?,
    val currency: String,
    val isLowBalance: Boolean,
    val lastUpdatedMillis: Long,
    val source: String = "REST"
)

data class SipAccount(
    val id: Long = 0L,
    val displayName: String,
    val username: String,
    val domain: String,
    val port: Int = 5060,
    val transport: SipTransport = SipTransport.UDP,
    val enabled: Boolean = true,
    val balanceApiUrl: String = "",
    val lowBalanceThreshold: Double = 2.0,
    val registrationStatus: SipRegistrationStatus = SipRegistrationStatus.DISABLED,
    val statusDetail: String = "",
    val balance: SipBalanceInfo? = null
) {
    val sipUri: String get() = "sip:$username@$domain"
}

data class RoutingRule(
    val id: Long = 0L,
    val prefix: String,
    val targetTransport: CallTransport,
    val targetSipAccountId: Long? = null,
    val label: String = "",
    val enabled: Boolean = true
)

@Serializable
enum class CallerIdCategory(val label: String) {
    VERIFIED("Verified"),
    PERSONAL("Personal"),
    BUSINESS("Business"),
    DELIVERY("Courier / Delivery"),
    BANK_FINANCE("Bank / MFS"),
    TELEMARKETING("Telemarketer"),
    SCAM_FRAUD("Scam / Fraud"),
    SPAM("Spam")
}

data class CallerIdProfile(
    val normalizedNumber: String,
    val displayNumber: String,
    val name: String,
    val category: CallerIdCategory = CallerIdCategory.PERSONAL,
    val operatorOrRegion: String = "",
    val spamScore: Int = 0, // 0..100
    val spamReportsCount: Int = 0,
    val isSpam: Boolean = false,
    val isVerified: Boolean = false,
    val isFromContacts: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class CallLogItem(
    val id: Long = 0L,
    val number: String,
    val contactName: String?,
    val direction: CallDirection,
    val transport: CallTransport,
    val simSlotIndex: Int? = null,
    val carrierOrAccountLabel: String = "",
    val sipAccountId: Long? = null,
    val timestampMillis: Long,
    val durationSeconds: Long,
    val isSpam: Boolean = false,
    val hasRecording: Boolean = false,
    val callerIdProfile: CallerIdProfile? = null
)

data class ContactItem(
    val id: String,
    val name: String,
    val phoneNumbers: List<String>,
    val photoUri: String? = null,
    val isStarred: Boolean = false,
    val t9Key: String = ""
)

data class SpeedDialEntry(
    val digit: Int,
    val name: String,
    val number: String,
    val preferredTransport: CallTransport = CallTransport.SIM_1,
    val preferredSipAccountId: Long? = null
)

data class BlockedNumber(
    val number: String,
    val reason: String = "Blocked by user",
    val isSpamReported: Boolean = false,
    val addedAtMillis: Long = System.currentTimeMillis()
)

data class MessageItem(
    val id: Long = 0L,
    val threadAddress: String,
    val contactName: String?,
    val body: String,
    val isOutgoing: Boolean,
    val channel: MessageChannel,
    val sipAccountId: Long? = null,
    val timestampMillis: Long,
    val deliveryStatus: MessageDeliveryStatus,
    val isRead: Boolean = true,
    val extractedOtp: String? = null
)

data class MessageThread(
    val threadAddress: String,
    val contactName: String?,
    val lastMessage: String,
    val lastTimestampMillis: Long,
    val lastChannel: MessageChannel,
    val unreadCount: Int,
    val latestOtp: String?,
    val callerIdProfile: CallerIdProfile? = null
)

enum class CallLogFilter(val label: String) {
    ALL("All"),
    MISSED("Missed"),
    SIP("AmarIP / SIP"),
    SPAM("Spam"),
    RECORDED("Recorded")
}

data class PostCallSummary(
    val number: String,
    val contactName: String?,
    val durationSeconds: Long,
    val direction: CallDirection,
    val transport: CallTransport,
    val routeLabel: String,
    val callerIdProfile: CallerIdProfile? = null
)

data class VaultRecording(
    val id: Long = 0L,
    val phoneNumber: String,
    val contactName: String?,
    val transport: CallTransport,
    val carrierOrAccountLabel: String,
    val timestampMillis: Long,
    val durationSeconds: Long,
    val encryptedFileName: String,
    val fileSizeBytes: Long,
    val notes: String = "",
    val tags: List<String> = emptyList(),
    val waveformPeaks: List<Float> = emptyList()
)

enum class ActiveCallStage {
    IDLE,
    DIALING,
    RINGING_INCOMING,
    ACTIVE,
    HOLDING,
    ENDED
}

data class ActiveCallState(
    val callId: String,
    val number: String,
    val contactName: String?,
    val transport: CallTransport,
    val routeLabel: String,
    val sipAccountId: Long? = null,
    val simSlotIndex: Int? = null,
    val stage: ActiveCallStage,
    val isIncoming: Boolean,
    val isMuted: Boolean = false,
    val isHold: Boolean = false,
    val isRecording: Boolean = false,
    val recordingSeconds: Long = 0L,
    val isHdVoice: Boolean = true,
    val audioRoute: AudioRoute = AudioRoute.EARPIECE,
    val connectedAtMillis: Long? = null,
    val startedAtMillis: Long = System.currentTimeMillis(),
    val elapsedSeconds: Long = 0L,
    val callerIdProfile: CallerIdProfile? = null,
    val stickyNote: String? = null,
    val isFakeCall: Boolean = false,
    val hasSecondaryCall: Boolean = false,
    val secondaryCallerLabel: String? = null,
    val isSecondaryRinging: Boolean = false,
    val canMergeCalls: Boolean = false
)

data class BackupProgressState(
    val isRunning: Boolean = false,
    val isRestore: Boolean = false,
    val progress: Float = 0f,
    val statusMessage: String = "Idle",
    val lastBackupMillis: Long? = null,
    val signedInEmail: String? = null,
    val driveFolderId: String? = null,
    val errorMessage: String? = null
)

@Serializable
data class RemoteUpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val releaseNotes: String,
    val mandatory: Boolean = false
)

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data object UpToDate : UpdateCheckState
    data class RemoteUpdateAvailable(val manifest: RemoteUpdateManifest) : UpdateCheckState
    data class Downloading(val progressPercent: Int, val title: String) : UpdateCheckState
    data class ReadyToInstall(val fileName: String, val verifiedSha256: Boolean) : UpdateCheckState
    data class Error(val message: String) : UpdateCheckState
}
