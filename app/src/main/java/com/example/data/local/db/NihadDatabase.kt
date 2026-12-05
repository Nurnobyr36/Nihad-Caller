package com.example.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.example.data.local.dao.BlockedNumberDao
import com.example.data.local.dao.CallLogDao
import com.example.data.local.dao.MessageDao
import com.example.data.local.dao.RoutingRuleDao
import com.example.data.local.dao.SipAccountDao
import com.example.data.local.dao.SpeedDialDao
import com.example.data.local.dao.VaultRecordingDao
import com.example.data.local.entity.BlockedNumberEntity
import com.example.data.local.entity.CallLogEntity
import com.example.data.local.entity.MessageEntity
import com.example.data.local.entity.RoutingRuleEntity
import com.example.data.local.entity.SipAccountEntity
import com.example.data.local.entity.SpeedDialEntity
import com.example.data.local.entity.VaultRecordingEntity
import com.example.domain.model.CallDirection
import com.example.domain.model.CallTransport
import com.example.domain.model.MessageChannel
import com.example.domain.model.MessageDeliveryStatus
import com.example.domain.model.SipRegistrationStatus
import com.example.domain.model.SipTransport

class NihadTypeConverters {
    @TypeConverter fun fromCallDirection(v: CallDirection): String = v.name
    @TypeConverter fun toCallDirection(v: String): CallDirection = CallDirection.valueOf(v)

    @TypeConverter fun fromCallTransport(v: CallTransport): String = v.name
    @TypeConverter fun toCallTransport(v: String): CallTransport = CallTransport.valueOf(v)

    @TypeConverter fun fromSipTransport(v: SipTransport): String = v.name
    @TypeConverter fun toSipTransport(v: String): SipTransport = SipTransport.valueOf(v)

    @TypeConverter fun fromSipRegStatus(v: SipRegistrationStatus): String = v.name
    @TypeConverter fun toSipRegStatus(v: String): SipRegistrationStatus = SipRegistrationStatus.valueOf(v)

    @TypeConverter fun fromMessageChannel(v: MessageChannel): String = v.name
    @TypeConverter fun toMessageChannel(v: String): MessageChannel = MessageChannel.valueOf(v)

    @TypeConverter fun fromDeliveryStatus(v: MessageDeliveryStatus): String = v.name
    @TypeConverter fun toDeliveryStatus(v: String): MessageDeliveryStatus = MessageDeliveryStatus.valueOf(v)
}

@Database(
    entities = [
        CallLogEntity::class,
        SipAccountEntity::class,
        RoutingRuleEntity::class,
        MessageEntity::class,
        VaultRecordingEntity::class,
        BlockedNumberEntity::class,
        SpeedDialEntity::class,
        com.example.data.local.entity.CallerIdEntity::class
    ],
    version = 2,
    exportSchema = false
)
@TypeConverters(NihadTypeConverters::class)
abstract class NihadDatabase : RoomDatabase() {
    abstract fun callLogDao(): CallLogDao
    abstract fun sipAccountDao(): SipAccountDao
    abstract fun routingRuleDao(): RoutingRuleDao
    abstract fun messageDao(): MessageDao
    abstract fun vaultRecordingDao(): VaultRecordingDao
    abstract fun blockedNumberDao(): BlockedNumberDao
    abstract fun speedDialDao(): SpeedDialDao
    abstract fun callerIdDao(): com.example.data.local.dao.CallerIdDao
}
