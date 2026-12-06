package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.BlockedNumberEntity
import com.example.data.local.entity.CallLogEntity
import com.example.data.local.entity.MessageEntity
import com.example.data.local.entity.RoutingRuleEntity
import com.example.data.local.entity.SipAccountEntity
import com.example.data.local.entity.SpeedDialEntity
import com.example.data.local.entity.VaultRecordingEntity
import com.example.domain.model.MessageDeliveryStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface CallLogDao {
    @Query("SELECT * FROM call_logs ORDER BY timestampMillis DESC")
    fun observeAllCallLogs(): Flow<List<CallLogEntity>>

    @Query("SELECT * FROM call_logs ORDER BY timestampMillis DESC")
    suspend fun getAllCallLogsOnce(): List<CallLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCallLog(entity: CallLogEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<CallLogEntity>)

    @Query("DELETE FROM call_logs WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM call_logs")
    suspend fun clearAll()
}

@Dao
interface SipAccountDao {
    @Query("SELECT * FROM sip_accounts ORDER BY id ASC")
    fun observeAllAccounts(): Flow<List<SipAccountEntity>>

    @Query("SELECT * FROM sip_accounts ORDER BY id ASC")
    suspend fun getAllAccountsOnce(): List<SipAccountEntity>

    @Query("SELECT * FROM sip_accounts WHERE id = :id LIMIT 1")
    suspend fun getAccountById(id: Long): SipAccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccount(entity: SipAccountEntity): Long

    @Update
    suspend fun updateAccount(entity: SipAccountEntity)

    @Query("DELETE FROM sip_accounts WHERE id = :id")
    suspend fun deleteAccount(id: Long)
}

@Dao
interface RoutingRuleDao {
    @Query("SELECT * FROM routing_rules ORDER BY LENGTH(prefix) DESC")
    fun observeAllRules(): Flow<List<RoutingRuleEntity>>

    @Query("SELECT * FROM routing_rules ORDER BY LENGTH(prefix) DESC")
    suspend fun getAllRulesOnce(): List<RoutingRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRule(rule: RoutingRuleEntity): Long

    @Query("DELETE FROM routing_rules WHERE id = :id")
    suspend fun deleteRule(id: Long)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages ORDER BY timestampMillis DESC")
    fun observeAllMessages(): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE threadAddress = :address ORDER BY timestampMillis ASC")
    fun observeThreadMessages(address: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE threadAddress IN (:addresses) ORDER BY timestampMillis ASC")
    fun observeThreadMessagesByVariants(addresses: List<String>): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages ORDER BY timestampMillis DESC")
    suspend fun getAllMessagesOnce(): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(entity: MessageEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<MessageEntity>)

    @Query("UPDATE messages SET deliveryStatus = :status WHERE id = :id")
    suspend fun updateDeliveryStatus(id: Long, status: MessageDeliveryStatus)

    @Query("UPDATE messages SET isRead = 1 WHERE threadAddress = :address")
    suspend fun markThreadRead(address: String)

    @Query("UPDATE messages SET isRead = 1 WHERE threadAddress IN (:addresses)")
    suspend fun markThreadReadVariants(addresses: List<String>)

    @Query("DELETE FROM messages WHERE threadAddress = :address")
    suspend fun deleteThread(address: String)

    @Query("DELETE FROM messages WHERE threadAddress IN (:addresses)")
    suspend fun deleteThreadVariants(addresses: List<String>)

    @Query("DELETE FROM messages WHERE extractedOtp IS NOT NULL AND isOutgoing = 0 AND timestampMillis < :cutoffMillis")
    suspend fun deleteOldOtpMessages(cutoffMillis: Long): Int
}

@Dao
interface VaultRecordingDao {
    @Query("SELECT * FROM vault_recordings ORDER BY timestampMillis DESC")
    fun observeAllRecordings(): Flow<List<VaultRecordingEntity>>

    @Query("SELECT * FROM vault_recordings ORDER BY timestampMillis DESC")
    suspend fun getAllRecordingsOnce(): List<VaultRecordingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecording(entity: VaultRecordingEntity): Long

    @Query("UPDATE vault_recordings SET notes = :notes, tagsCsv = :tagsCsv WHERE id = :id")
    suspend fun updateNotesAndTags(id: Long, notes: String, tagsCsv: String)

    @Query("DELETE FROM vault_recordings WHERE id = :id")
    suspend fun deleteRecording(id: Long)
}

@Dao
interface BlockedNumberDao {
    @Query("SELECT * FROM blocked_numbers ORDER BY addedAtMillis DESC")
    fun observeBlockedNumbers(): Flow<List<BlockedNumberEntity>>

    @Query("SELECT * FROM blocked_numbers")
    suspend fun getAllBlockedOnce(): List<BlockedNumberEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM blocked_numbers WHERE number = :normalizedNumber)")
    suspend fun isBlocked(normalizedNumber: String): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM blocked_numbers WHERE number IN (:variants))")
    suspend fun isBlockedAny(variants: List<String>): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun blockNumber(entity: BlockedNumberEntity)

    @Query("DELETE FROM blocked_numbers WHERE number = :number")
    suspend fun unblockNumber(number: String)

    @Query("DELETE FROM blocked_numbers WHERE number IN (:variants)")
    suspend fun unblockNumberVariants(variants: List<String>)
}

@Dao
interface SpeedDialDao {
    @Query("SELECT * FROM speed_dials ORDER BY digit ASC")
    fun observeSpeedDials(): Flow<List<SpeedDialEntity>>

    @Query("SELECT * FROM speed_dials WHERE digit = :digit LIMIT 1")
    suspend fun getSpeedDial(digit: Int): SpeedDialEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSpeedDial(entity: SpeedDialEntity)

    @Query("DELETE FROM speed_dials WHERE digit = :digit")
    suspend fun deleteSpeedDial(digit: Int)
}

@Dao
interface CallerIdDao {
    @Query("SELECT * FROM caller_id_directory ORDER BY updatedAtMillis DESC")
    fun observeAllCallerIds(): Flow<List<com.example.data.local.entity.CallerIdEntity>>

    @Query("SELECT * FROM caller_id_directory ORDER BY updatedAtMillis DESC")
    suspend fun getAllCallerIdsOnce(): List<com.example.data.local.entity.CallerIdEntity>

    @Query("SELECT * FROM caller_id_directory WHERE normalizedNumber = :normalizedNumber LIMIT 1")
    suspend fun findByNumber(normalizedNumber: String): com.example.data.local.entity.CallerIdEntity?

    @Query("SELECT * FROM caller_id_directory WHERE normalizedNumber LIKE '%' || :query || '%' OR name LIKE '%' || :query || '%' ORDER BY isVerified DESC, spamReportsCount DESC LIMIT 25")
    suspend fun searchDirectory(query: String): List<com.example.data.local.entity.CallerIdEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCallerId(entity: com.example.data.local.entity.CallerIdEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSeedCallerIds(entities: List<com.example.data.local.entity.CallerIdEntity>)

    @Query("DELETE FROM caller_id_directory WHERE normalizedNumber = :normalizedNumber")
    suspend fun deleteCallerId(normalizedNumber: String)
}
