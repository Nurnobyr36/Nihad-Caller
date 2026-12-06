package com.example.data.repository

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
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
import com.example.data.local.security.SecureStorageManager
import com.example.domain.model.BlockedNumber
import com.example.domain.model.CallDirection
import com.example.domain.model.CallLogItem
import com.example.domain.model.CallTransport
import com.example.domain.model.ContactItem
import com.example.domain.model.MessageChannel
import com.example.domain.model.MessageDeliveryStatus
import com.example.domain.model.MessageItem
import com.example.domain.model.MessageThread
import com.example.domain.model.RoutingRule
import com.example.domain.model.SipAccount
import com.example.domain.model.SipTransport
import com.example.domain.model.SpeedDialEntry
import com.example.domain.model.VaultRecording
import com.example.service.sip.SipEngineManager
import com.example.service.sms.SmsStatusReceiver
import com.example.service.telecom.CallStateOrchestrator
import com.example.service.telecom.DualSimHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CallRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val callLogDao: CallLogDao,
    private val blockedNumberDao: BlockedNumberDao,
    private val speedDialDao: SpeedDialDao,
    private val routingRuleDao: RoutingRuleDao,
    private val sipAccountDao: SipAccountDao,
    private val dualSimHelper: DualSimHelper,
    private val sipEngineManager: SipEngineManager,
    private val orchestrator: CallStateOrchestrator,
    private val callerIdRepository: CallerIdRepository,
    private val appPreferences: com.example.data.local.prefs.AppPreferences
) {
    private val _contactsFlow = MutableStateFlow<List<ContactItem>>(emptyList())
    val contactsFlow: StateFlow<List<ContactItem>> = _contactsFlow.asStateFlow()

    val callLogsFlow: Flow<List<CallLogItem>> = kotlinx.coroutines.flow.combine(
        callLogDao.observeAllCallLogs(),
        callerIdRepository.directoryFlow,
        _contactsFlow
    ) { list, directory, contacts ->
        val dirMap = directory.associateBy { it.normalizedNumber }
        val contactMap = buildMap<String, String> {
            contacts.forEach { contact ->
                contact.phoneNumbers.forEach { num ->
                    val key = canonicalPhoneKey(num)
                    if (key.isNotBlank()) putIfAbsent(key, contact.name)
                    val norm = CallerIdRepository.normalizeNumber(num)
                    if (norm.isNotBlank()) putIfAbsent(norm, contact.name)
                }
            }
        }
        list.map {
            val norm = CallerIdRepository.normalizeNumber(it.number)
            val key = canonicalPhoneKey(it.number)
            val profile = dirMap[norm]
                ?: (if (norm.length >= 11) dirMap[norm.takeLast(11)] else null)
            val deviceName = contactMap[key] ?: contactMap[norm]
            val existingName = it.contactName?.takeIf { n ->
                n.isNotBlank() && !n.equals("Unknown", ignoreCase = true)
            }
            val resolvedName = existingName ?: deviceName ?: profile?.name
            CallLogItem(
                id = it.id,
                number = it.number,
                contactName = resolvedName,
                direction = it.direction,
                transport = it.transport,
                simSlotIndex = it.simSlotIndex,
                carrierOrAccountLabel = it.carrierOrAccountLabel,
                sipAccountId = it.sipAccountId,
                timestampMillis = it.timestampMillis,
                durationSeconds = it.durationSeconds,
                isSpam = it.isSpam || profile?.isSpam == true,
                hasRecording = it.hasRecording,
                callerIdProfile = profile
            )
        }
    }.flowOn(Dispatchers.Default)

    val blockedNumbersFlow: Flow<List<BlockedNumber>> = blockedNumberDao.observeBlockedNumbers().map { list ->
        list.map { BlockedNumber(it.number, it.reason, it.isSpamReported, it.addedAtMillis) }
    }

    val speedDialsFlow: Flow<List<SpeedDialEntry>> = speedDialDao.observeSpeedDials().map { list ->
        list.map { SpeedDialEntry(it.digit, it.name, it.number, it.preferredTransport, it.preferredSipAccountId) }
    }

    suspend fun loadDeviceContacts(forceRefresh: Boolean = true): List<ContactItem> = withContext(Dispatchers.IO) {
        if (!forceRefresh && _contactsFlow.value.isNotEmpty()) {
            return@withContext _contactsFlow.value
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return@withContext emptyList()
        }
        val map = linkedMapOf<String, MutableList<String>>()
        val names = mutableMapOf<String, String>()
        val photos = mutableMapOf<String, String?>()
        val starred = mutableMapOf<String, Boolean>()

        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.PHOTO_URI,
                ContactsContract.CommonDataKinds.Phone.STARRED
            ),
            null,
            null,
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
        )?.use { c ->
            val idIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val nameIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val photoIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_URI)
            val starIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.STARRED)
            while (c.moveToNext()) {
                val id = c.getString(idIdx) ?: continue
                val name = c.getString(nameIdx) ?: "Unknown"
                val num = c.getString(numIdx)?.trim() ?: continue
                names[id] = name
                if (photoIdx >= 0) photos[id] = c.getString(photoIdx)
                if (starIdx >= 0) starred[id] = c.getInt(starIdx) == 1
                val list = map.getOrPut(id) { mutableListOf() }
                if (!list.contains(num)) list.add(num)
            }
        }

        val loaded = map.entries.map { (id, numbers) ->
            val name = names[id] ?: "Unknown"
            ContactItem(
                id = id,
                name = name,
                phoneNumbers = numbers,
                photoUri = photos[id],
                isStarred = starred[id] ?: false,
                t9Key = toT9Digits(name)
            )
        }
        _contactsFlow.value = loaded
        loaded
    }

    @SuppressLint("MissingPermission")
    suspend fun syncSystemCallLogs() = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
            return@withContext
        }
        val existingLogs = callLogDao.getAllCallLogsOnce()
        val toInsert = mutableListOf<CallLogEntity>()
        runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(
                    CallLog.Calls.NUMBER,
                    CallLog.Calls.CACHED_NAME,
                    CallLog.Calls.TYPE,
                    CallLog.Calls.DATE,
                    CallLog.Calls.DURATION,
                    CallLog.Calls.PHONE_ACCOUNT_ID
                ),
                null,
                null,
                "${CallLog.Calls.DATE} DESC"
            )?.use { c ->
                val numIdx = c.getColumnIndex(CallLog.Calls.NUMBER)
                val nameIdx = c.getColumnIndex(CallLog.Calls.CACHED_NAME)
                val typeIdx = c.getColumnIndex(CallLog.Calls.TYPE)
                val dateIdx = c.getColumnIndex(CallLog.Calls.DATE)
                val durIdx = c.getColumnIndex(CallLog.Calls.DURATION)
                val accIdx = c.getColumnIndex(CallLog.Calls.PHONE_ACCOUNT_ID)
                var count = 0
                while (c.moveToNext() && count < 100) {
                    count++
                    val number = if (numIdx >= 0) c.getString(numIdx) else null
                    if (number.isNullOrBlank()) continue
                    val ts = if (dateIdx >= 0) c.getLong(dateIdx) else continue
                    val normNew = canonicalPhoneKey(number)
                    val alreadyLogged = existingLogs.any { ex ->
                        kotlin.math.abs(ex.timestampMillis - ts) <= 20_000L &&
                            canonicalPhoneKey(ex.number) == normNew
                    }
                    if (alreadyLogged) continue
                    val type = if (typeIdx >= 0) c.getInt(typeIdx) else CallLog.Calls.INCOMING_TYPE
                    val direction = when (type) {
                        CallLog.Calls.INCOMING_TYPE -> CallDirection.INCOMING
                        CallLog.Calls.OUTGOING_TYPE -> CallDirection.OUTGOING
                        CallLog.Calls.MISSED_TYPE -> CallDirection.MISSED
                        CallLog.Calls.REJECTED_TYPE -> CallDirection.REJECTED
                        CallLog.Calls.BLOCKED_TYPE -> CallDirection.BLOCKED
                        else -> CallDirection.INCOMING
                    }
                    val accId = if (accIdx >= 0) c.getString(accIdx).orEmpty() else ""
                    val isSim2 = dualSimHelper.isSlotTwoAccountId(accId)
                    toInsert.add(
                        CallLogEntity(
                            number = number,
                            contactName = if (nameIdx >= 0) c.getString(nameIdx) else null,
                            direction = direction,
                            transport = if (isSim2) CallTransport.SIM_2 else CallTransport.SIM_1,
                            simSlotIndex = if (isSim2) 1 else 0,
                            carrierOrAccountLabel = if (isSim2) "SIM 2" else "SIM 1",
                            timestampMillis = ts,
                            durationSeconds = if (durIdx >= 0) c.getLong(durIdx) else 0L
                        )
                    )
                }
            }
        }
        if (toInsert.isNotEmpty()) callLogDao.insertAll(toInsert)
    }

    private fun canonicalPhoneKey(raw: String): String {
        val norm = CallerIdRepository.normalizeNumber(raw)
        return when {
            norm.startsWith("8801") && norm.length == 13 -> "0${norm.drop(3)}"
            norm.length > 11 -> norm.takeLast(11)
            else -> norm
        }
    }

    suspend fun placeSmartCall(
        number: String,
        contactName: String?,
        selectedTransport: CallTransport,
        selectedSipAccountId: Long?
    ): Boolean {
        val clean = number.trim()
        if (clean.isEmpty()) return false

        // Evaluate prefix-based auto-routing rules first
        val matchingRule = routingRuleDao.getAllRulesOnce()
            .firstOrNull { it.enabled && clean.startsWith(it.prefix) }

        val effectiveTransport = matchingRule?.targetTransport ?: selectedTransport
        val effectiveSipId = matchingRule?.targetSipAccountId ?: selectedSipAccountId

        return if (effectiveTransport == CallTransport.SIP && effectiveSipId != null) {
            val entity = sipAccountDao.getAccountById(effectiveSipId)
            if (entity != null) {
                val settings = appPreferences.settingsFlow.firstOrNull()
                val dialTarget = if (settings?.amarIpAutoPrefix880 == true && clean.startsWith("01") && clean.length == 11) {
                    "88$clean"
                } else {
                    clean
                }
                val acc = SipAccount(
                    id = entity.id,
                    displayName = entity.displayName,
                    username = entity.username,
                    domain = entity.domain,
                    port = entity.port,
                    transport = entity.transport,
                    enabled = entity.enabled
                )
                val callId = sipEngineManager.startOutgoingSipCall(acc, dialTarget, contactName)
                if (callId != null) {
                    orchestrator.syncFromSipState()
                    orchestrator.launchInCallActivity()
                    true
                } else false
            } else false
        } else {
            val slotIndex = if (effectiveTransport == CallTransport.SIM_2) 1 else 0
            val placed = dualSimHelper.placeSimCall(clean, slotIndex)
            if (placed && !dualSimHelper.isDefaultDialer()) {
                callLogDao.insertCallLog(
                    CallLogEntity(
                        number = clean,
                        contactName = contactName,
                        direction = CallDirection.OUTGOING,
                        transport = effectiveTransport,
                        simSlotIndex = slotIndex,
                        carrierOrAccountLabel = "SIM ${slotIndex + 1}",
                        timestampMillis = System.currentTimeMillis(),
                        durationSeconds = 0L
                    )
                )
            }
            placed
        }
    }

    suspend fun blockNumber(number: String, reason: String = "Spam / Blocked", spam: Boolean = true) {
        val norm = CallerIdRepository.normalizeNumber(number)
            .ifBlank { number.replace(Regex("[^+0-9]"), "") }
        if (norm.isBlank()) return
        blockedNumberDao.blockNumber(BlockedNumberEntity(norm, reason, spam))
    }

    suspend fun unblockNumber(number: String) =
        blockedNumberDao.unblockNumberVariants(MessagingRepository.addressVariants(number))

    suspend fun setSpeedDial(entry: SpeedDialEntry) {
        speedDialDao.upsertSpeedDial(
            SpeedDialEntity(entry.digit, entry.name, entry.number, entry.preferredTransport, entry.preferredSipAccountId)
        )
    }

    suspend fun deleteSpeedDial(digit: Int) = speedDialDao.deleteSpeedDial(digit)
    suspend fun deleteCallLog(id: Long) = callLogDao.deleteById(id)

    companion object {
        fun toT9Digits(text: String): String = text.uppercase().mapNotNull { ch ->
            when (ch) {
                'A', 'B', 'C' -> '2'
                'D', 'E', 'F' -> '3'
                'G', 'H', 'I' -> '4'
                'J', 'K', 'L' -> '5'
                'M', 'N', 'O' -> '6'
                'P', 'Q', 'R', 'S' -> '7'
                'T', 'U', 'V' -> '8'
                'W', 'X', 'Y', 'Z' -> '9'
                in '0'..'9' -> ch
                else -> null
            }
        }.joinToString("")
    }
}

@Singleton
class SipRepository @Inject constructor(
    private val sipAccountDao: SipAccountDao,
    private val routingRuleDao: RoutingRuleDao,
    private val secureStorage: SecureStorageManager,
    private val sipEngineManager: SipEngineManager
) {
    val accountsFlow: Flow<List<SipAccount>> = sipEngineManager.accountsFlow

    val routingRulesFlow: Flow<List<RoutingRule>> = routingRuleDao.observeAllRules().map { list ->
        list.map { RoutingRule(it.id, it.prefix, it.targetTransport, it.targetSipAccountId, it.label, it.enabled) }
    }

    suspend fun saveAccount(
        id: Long,
        displayName: String,
        username: String,
        password: String,
        domain: String,
        port: Int,
        transport: SipTransport,
        enabled: Boolean,
        balanceApiUrl: String,
        lowBalanceThreshold: Double
    ): Long {
        val existing = if (id > 0L) sipAccountDao.getAccountById(id) else null
        val savedId = sipAccountDao.upsertAccount(
            SipAccountEntity(
                id = id,
                displayName = displayName.trim(),
                username = username.trim(),
                domain = domain.trim(),
                port = port,
                transport = transport,
                enabled = enabled,
                balanceApiUrl = balanceApiUrl.trim(),
                lowBalanceThreshold = lowBalanceThreshold,
                lastBalanceText = existing?.lastBalanceText,
                lastBalanceNumeric = existing?.lastBalanceNumeric,
                lastBalanceCurrency = existing?.lastBalanceCurrency ?: "USD",
                lastBalanceUpdatedMillis = existing?.lastBalanceUpdatedMillis ?: 0L
            )
        )
        val effectivePassword = if (password.isNotEmpty()) password else secureStorage.getSipPassword(savedId)
        secureStorage.saveSipPassword(savedId, effectivePassword)

        val account = SipAccount(
            id = savedId,
            displayName = displayName.trim(),
            username = username.trim(),
            domain = domain.trim(),
            port = port,
            transport = transport,
            enabled = enabled,
            balanceApiUrl = balanceApiUrl.trim(),
            lowBalanceThreshold = lowBalanceThreshold
        )
        sipEngineManager.registerAccount(account, effectivePassword)
        return savedId
    }

    fun getPasswordForAccount(accountId: Long): String = secureStorage.getSipPassword(accountId)

    suspend fun toggleAccount(account: SipAccount, enabled: Boolean) {
        val entity = sipAccountDao.getAccountById(account.id) ?: return
        sipAccountDao.updateAccount(entity.copy(enabled = enabled))
        val pwd = secureStorage.getSipPassword(account.id)
        sipEngineManager.registerAccount(account.copy(enabled = enabled), pwd)
    }

    suspend fun deleteAccount(accountId: Long) {
        sipEngineManager.unregisterAccount(accountId)
        sipAccountDao.deleteAccount(accountId)
        secureStorage.deleteSipPassword(accountId)
    }

    suspend fun refreshAllBalances() = sipEngineManager.refreshAllBalances()

    suspend fun saveRoutingRule(rule: RoutingRule) {
        routingRuleDao.upsertRule(
            RoutingRuleEntity(
                id = rule.id,
                prefix = rule.prefix.trim(),
                targetTransport = rule.targetTransport,
                targetSipAccountId = rule.targetSipAccountId,
                label = rule.label.trim(),
                enabled = rule.enabled
            )
        )
    }

    suspend fun deleteRoutingRule(id: Long) = routingRuleDao.deleteRule(id)
}

@Singleton
class MessagingRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val messageDao: MessageDao,
    private val dualSimHelper: DualSimHelper,
    private val sipEngineManager: SipEngineManager,
    private val callerIdRepository: CallerIdRepository,
    private val callRepository: CallRepository
) {
    val threadsFlow: Flow<List<MessageThread>> = kotlinx.coroutines.flow.combine(
        messageDao.observeAllMessages(),
        callerIdRepository.directoryFlow,
        callRepository.contactsFlow
    ) { all, directory, contacts ->
        val dirMap = directory.associateBy { it.normalizedNumber }
        val contactMap = buildMap<String, String> {
            contacts.forEach { contact ->
                contact.phoneNumbers.forEach { num ->
                    val key = threadGroupKey(num)
                    if (key.isNotBlank()) putIfAbsent(key, contact.name)
                }
            }
        }
        all.groupBy { threadGroupKey(it.threadAddress) }.map { (groupKey, msgs) ->
            val sorted = msgs.sortedByDescending { it.timestampMillis }
            val latest = sorted.first()
            val displayAddr = latest.threadAddress
            val norm = CallerIdRepository.normalizeNumber(groupKey)
            val profile = dirMap[norm]
                ?: (if (norm.length >= 11) dirMap[norm.takeLast(11)] else null)
            val resolvedName = contactMap[groupKey]
                ?: sorted.firstNotNullOfOrNull { it.contactName?.takeIf { n -> n.isNotBlank() && !n.equals("Unknown", true) } }
                ?: profile?.name
            MessageThread(
                threadAddress = displayAddr,
                contactName = resolvedName,
                lastMessage = latest.body,
                lastTimestampMillis = latest.timestampMillis,
                lastChannel = latest.channel,
                unreadCount = msgs.count { !it.isRead && !it.isOutgoing },
                latestOtp = sorted.firstOrNull { it.extractedOtp != null }?.extractedOtp,
                callerIdProfile = profile
            )
        }.sortedByDescending { it.lastTimestampMillis }
    }.flowOn(Dispatchers.Default)

    fun observeThread(address: String): Flow<List<MessageItem>> =
        messageDao.observeThreadMessagesByVariants(addressVariants(address)).map { list ->
            list.map {
                MessageItem(
                    id = it.id,
                    threadAddress = it.threadAddress,
                    contactName = it.contactName,
                    body = it.body,
                    isOutgoing = it.isOutgoing,
                    channel = it.channel,
                    sipAccountId = it.sipAccountId,
                    timestampMillis = it.timestampMillis,
                    deliveryStatus = it.deliveryStatus,
                    isRead = it.isRead,
                    extractedOtp = it.extractedOtp
                )
            }
        }

    suspend fun markThreadRead(address: String) = messageDao.markThreadReadVariants(addressVariants(address))

    suspend fun deleteThread(address: String) = messageDao.deleteThreadVariants(addressVariants(address))

    suspend fun cleanupOldOtps(olderThanHours: Long = 24L): Int {
        val cutoff = System.currentTimeMillis() - olderThanHours * 3_600_000L
        return messageDao.deleteOldOtpMessages(cutoff)
    }

    suspend fun sendMessage(
        address: String,
        contactName: String?,
        body: String,
        channel: MessageChannel,
        sipAccountId: Long?,
        allowComposerFallback: Boolean = true
    ) {
        val cleanBody = body.trim()
        val cleanAddr = address.trim()
        if (cleanBody.isEmpty() || cleanAddr.isEmpty()) return

        val msgId = messageDao.insertMessage(
            MessageEntity(
                threadAddress = cleanAddr,
                contactName = contactName,
                body = cleanBody,
                isOutgoing = true,
                channel = channel,
                sipAccountId = sipAccountId,
                timestampMillis = System.currentTimeMillis(),
                deliveryStatus = MessageDeliveryStatus.SENDING,
                isRead = true
            )
        )

        if (channel == MessageChannel.SIP_MESSAGE && sipAccountId != null) {
            val ok = sipEngineManager.sendSipInstantMessage(sipAccountId, cleanAddr, cleanBody)
            messageDao.updateDeliveryStatus(
                msgId,
                if (ok) MessageDeliveryStatus.SENT else MessageDeliveryStatus.FAILED
            )
        } else {
            val slotIndex = if (channel == MessageChannel.SMS_SIM_2) 1 else 0
            val subId = dualSimHelper.simSlots.value.firstOrNull { it.slotIndex == slotIndex }?.subscriptionId ?: -1
            val hasSmsPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
            if (!hasSmsPerm) {
                if (allowComposerFallback) {
                    val launched = runCatching {
                        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(cleanAddr)}")).apply {
                            putExtra("sms_body", cleanBody)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                        true
                    }.getOrDefault(false)
                    messageDao.updateDeliveryStatus(
                        msgId,
                        if (launched) MessageDeliveryStatus.SENT else MessageDeliveryStatus.FAILED
                    )
                } else {
                    messageDao.updateDeliveryStatus(msgId, MessageDeliveryStatus.FAILED)
                }
                return
            }

            runCatching {
                val smsMgr = if (subId > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    context.getSystemService(SmsManager::class.java)?.createForSubscriptionId(subId)
                } else if (subId > 0) {
                    @Suppress("DEPRECATION")
                    SmsManager.getSmsManagerForSubscriptionId(subId)
                } else {
                    context.getSystemService(SmsManager::class.java)
                }

                val sentIntent = PendingIntent.getBroadcast(
                    context,
                    msgId.toInt(),
                    Intent(context, SmsStatusReceiver::class.java).apply {
                        action = SmsStatusReceiver.ACTION_SMS_SENT
                        putExtra(SmsStatusReceiver.EXTRA_MESSAGE_ID, msgId)
                    },
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                val deliveredIntent = PendingIntent.getBroadcast(
                    context,
                    msgId.toInt() + 10000,
                    Intent(context, SmsStatusReceiver::class.java).apply {
                        action = SmsStatusReceiver.ACTION_SMS_DELIVERED
                        putExtra(SmsStatusReceiver.EXTRA_MESSAGE_ID, msgId)
                    },
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                val parts = smsMgr?.divideMessage(cleanBody) ?: arrayListOf(cleanBody)
                if (parts.size > 1) {
                    val sentIntents = ArrayList<PendingIntent?>(parts.size)
                    val deliveredIntents = ArrayList<PendingIntent?>(parts.size)
                    for (i in parts.indices) {
                        if (i == parts.lastIndex) {
                            sentIntents.add(sentIntent)
                            deliveredIntents.add(deliveredIntent)
                        } else {
                            sentIntents.add(null)
                            deliveredIntents.add(null)
                        }
                    }
                    smsMgr?.sendMultipartTextMessage(cleanAddr, null, parts, sentIntents, deliveredIntents)
                } else {
                    smsMgr?.sendTextMessage(cleanAddr, null, cleanBody, sentIntent, deliveredIntent)
                }
            }.onFailure {
                messageDao.updateDeliveryStatus(msgId, MessageDeliveryStatus.FAILED)
            }
        }
    }

    suspend fun syncSystemSms() = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            return@withContext
        }
        val existingByGroup = messageDao.getAllMessagesOnce().groupBy { threadGroupKey(it.threadAddress) }
        val toInsert = mutableListOf<MessageEntity>()
        runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE, Telephony.Sms.SUBSCRIPTION_ID),
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            )?.use { c ->
                val addrIdx = c.getColumnIndex(Telephony.Sms.ADDRESS)
                val bodyIdx = c.getColumnIndex(Telephony.Sms.BODY)
                val dateIdx = c.getColumnIndex(Telephony.Sms.DATE)
                val typeIdx = c.getColumnIndex(Telephony.Sms.TYPE)
                val subIdx = c.getColumnIndex(Telephony.Sms.SUBSCRIPTION_ID)
                var count = 0
                while (c.moveToNext() && count < 100) {
                    count++
                    val addr = if (addrIdx >= 0) c.getString(addrIdx) else null
                    if (addr.isNullOrBlank()) continue
                    val ts = if (dateIdx >= 0) c.getLong(dateIdx) else continue
                    val body = if (bodyIdx >= 0) c.getString(bodyIdx).orEmpty() else ""
                    val trimmedBody = body.trim()
                    val groupKey = threadGroupKey(addr)
                    val alreadyExists = existingByGroup[groupKey].orEmpty().any { ex ->
                        ex.timestampMillis == ts ||
                            (ex.body.trim() == trimmedBody && kotlin.math.abs(ex.timestampMillis - ts) <= 30_000L)
                    } || toInsert.any { ins ->
                        threadGroupKey(ins.threadAddress) == groupKey &&
                            ins.body.trim() == trimmedBody &&
                            kotlin.math.abs(ins.timestampMillis - ts) <= 30_000L
                    }
                    if (alreadyExists) continue
                    val type = if (typeIdx >= 0) c.getInt(typeIdx) else Telephony.Sms.MESSAGE_TYPE_INBOX
                    val sub = if (subIdx >= 0) c.getInt(subIdx) else -1
                    val isOut = type == Telephony.Sms.MESSAGE_TYPE_SENT
                    val isSim2 = dualSimHelper.isSlotTwo(sub)
                    toInsert.add(
                        MessageEntity(
                            threadAddress = addr,
                            contactName = null,
                            body = body,
                            isOutgoing = isOut,
                            channel = if (isSim2) MessageChannel.SMS_SIM_2 else MessageChannel.SMS_SIM_1,
                            timestampMillis = ts,
                            deliveryStatus = if (isOut) MessageDeliveryStatus.DELIVERED else MessageDeliveryStatus.RECEIVED,
                            isRead = true,
                            extractedOtp = SipEngineManager.extractOtp(body)
                        )
                    )
                }
            }
        }
        if (toInsert.isNotEmpty()) messageDao.insertAll(toInsert)
    }

    companion object {
        fun threadGroupKey(rawAddress: String): String {
            val trimmed = rawAddress.trim()
            val digitsOnly = trimmed.filter { it.isDigit() }
            if (digitsOnly.length < 7 || trimmed.any { it.isLetter() && !trimmed.startsWith("sip:", true) }) {
                return trimmed
            }
            val norm = CallerIdRepository.normalizeNumber(trimmed)
            return when {
                norm.startsWith("8801") && norm.length == 13 -> "0${norm.drop(3)}"
                norm.isNotEmpty() -> norm
                else -> trimmed
            }
        }

        fun addressVariants(address: String): List<String> {
            val trimmed = address.trim()
            val norm = CallerIdRepository.normalizeNumber(trimmed)
            val set = linkedSetOf(trimmed)
            if (norm.isNotEmpty()) {
                set.add(norm)
                set.add("+$norm")
                if (norm.startsWith("01") && norm.length == 11) {
                    set.add("88$norm")
                    set.add("+88$norm")
                } else if (norm.startsWith("8801") && norm.length == 13) {
                    val local = "0${norm.drop(3)}"
                    set.add(local)
                    set.add("88$local")
                    set.add("+88$local")
                }
            }
            return set.toList()
        }
    }
}

@Singleton
class VaultRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val vaultDao: VaultRecordingDao,
    private val secureStorage: SecureStorageManager
) {
    val recordingsFlow: Flow<List<VaultRecording>> = vaultDao.observeAllRecordings().map { list ->
        list.map {
            VaultRecording(
                id = it.id,
                phoneNumber = it.phoneNumber,
                contactName = it.contactName,
                transport = it.transport,
                carrierOrAccountLabel = it.carrierOrAccountLabel,
                timestampMillis = it.timestampMillis,
                durationSeconds = it.durationSeconds,
                encryptedFileName = it.encryptedFileName,
                fileSizeBytes = it.fileSizeBytes,
                notes = it.notes,
                tags = it.tagsCsv.split(",").map { t -> t.trim() }.filter { t -> t.isNotEmpty() },
                waveformPeaks = it.waveformCsv.split(",").mapNotNull { p -> p.toFloatOrNull() }
            )
        }
    }

    suspend fun decryptForPlayback(recording: VaultRecording) =
        secureStorage.decryptToTempFile(
            recording.encryptedFileName,
            if (recording.encryptedFileName.contains(".wav")) ".wav" else ".m4a"
        )

    suspend fun createShareUri(recording: VaultRecording): Uri {
        val file = decryptForPlayback(recording)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    suspend fun updateNotesAndTags(id: Long, notes: String, tags: List<String>) {
        vaultDao.updateNotesAndTags(id, notes, tags.joinToString(","))
    }

    suspend fun deleteRecording(recording: VaultRecording) {
        secureStorage.deleteVaultFile(recording.encryptedFileName)
        vaultDao.deleteRecording(recording.id)
    }
}
