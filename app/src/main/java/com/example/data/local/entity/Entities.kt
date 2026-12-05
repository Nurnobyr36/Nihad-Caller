package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.domain.model.CallDirection
import com.example.domain.model.CallTransport
import com.example.domain.model.MessageChannel
import com.example.domain.model.MessageDeliveryStatus
import com.example.domain.model.SipRegistrationStatus
import com.example.domain.model.SipTransport

@Entity(tableName = "call_logs")
data class CallLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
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
    val hasRecording: Boolean = false
)

@Entity(tableName = "sip_accounts")
data class SipAccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val displayName: String,
    val username: String,
    val domain: String,
    val port: Int = 5060,
    val transport: SipTransport = SipTransport.UDP,
    val enabled: Boolean = true,
    val balanceApiUrl: String = "",
    val lowBalanceThreshold: Double = 2.0,
    val lastBalanceText: String? = null,
    val lastBalanceNumeric: Double? = null,
    val lastBalanceCurrency: String = "USD",
    val lastBalanceUpdatedMillis: Long = 0L,
    val lastRegistrationStatus: SipRegistrationStatus = SipRegistrationStatus.DISABLED
)

@Entity(tableName = "routing_rules")
data class RoutingRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val prefix: String,
    val targetTransport: CallTransport,
    val targetSipAccountId: Long? = null,
    val label: String = "",
    val enabled: Boolean = true
)

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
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

@Entity(tableName = "vault_recordings")
data class VaultRecordingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val phoneNumber: String,
    val contactName: String?,
    val transport: CallTransport,
    val carrierOrAccountLabel: String,
    val timestampMillis: Long,
    val durationSeconds: Long,
    val encryptedFileName: String,
    val fileSizeBytes: Long,
    val notes: String = "",
    val tagsCsv: String = "",
    val waveformCsv: String = ""
)

@Entity(tableName = "blocked_numbers")
data class BlockedNumberEntity(
    @PrimaryKey val number: String,
    val reason: String = "Blocked by user",
    val isSpamReported: Boolean = false,
    val addedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "speed_dials")
data class SpeedDialEntity(
    @PrimaryKey val digit: Int,
    val name: String,
    val number: String,
    val preferredTransport: CallTransport = CallTransport.SIM_1,
    val preferredSipAccountId: Long? = null
)

@Entity(tableName = "caller_id_directory")
data class CallerIdEntity(
    @PrimaryKey val normalizedNumber: String,
    val displayNumber: String,
    val name: String,
    val category: String,
    val operatorOrRegion: String = "",
    val spamScore: Int = 0,
    val spamReportsCount: Int = 0,
    val isSpam: Boolean = false,
    val isVerified: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis()
)
