package com.example.service.sip

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.data.local.dao.MessageDao
import com.example.data.local.dao.SipAccountDao
import com.example.data.local.entity.MessageEntity
import com.example.data.local.entity.SipAccountEntity
import com.example.data.local.security.SecureStorageManager
import com.example.data.remote.GenericBalancePayload
import com.example.data.remote.SipBalanceApi
import com.example.domain.model.ActiveCallStage
import com.example.domain.model.ActiveCallState
import com.example.domain.model.CallTransport
import com.example.domain.model.MessageChannel
import com.example.domain.model.MessageDeliveryStatus
import com.example.domain.model.SipAccount
import com.example.domain.model.SipBalanceInfo
import com.example.domain.model.SipRegistrationStatus
import com.example.service.recorder.SmartCallRecorder
import com.squareup.moshi.Moshi
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SipCallEvent {
    data class IncomingCall(
        val callId: String,
        val accountId: Long,
        val remoteNumber: String,
        val accountLabel: String
    ) : SipCallEvent

    data class CallConnected(val callId: String) : SipCallEvent
    data class CallEnded(val callId: String, val reason: String) : SipCallEvent
}

@Singleton
class SipEngineManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sipAccountDao: SipAccountDao,
    private val messageDao: MessageDao,
    private val secureStorage: SecureStorageManager,
    private val sipBalanceApi: SipBalanceApi,
    private val moshi: Moshi,
    private val smartCallRecorder: SmartCallRecorder
) : SipProtocolCallbacks {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val protocolEngine = SipProtocolEngine(this)

    private val _statusDetails = MutableStateFlow<Map<Long, String>>(emptyMap())
    val statusDetails: StateFlow<Map<Long, String>> = _statusDetails.asStateFlow()

    private val _liveStatusOverrides = MutableStateFlow<Map<Long, SipRegistrationStatus>>(emptyMap())
    val liveStatusOverrides: StateFlow<Map<Long, SipRegistrationStatus>> = _liveStatusOverrides.asStateFlow()

    private val _callEvents = MutableSharedFlow<SipCallEvent>(extraBufferCapacity = 16)
    val callEvents: SharedFlow<SipCallEvent> = _callEvents.asSharedFlow()

    private val _activeSipCall = MutableStateFlow<ActiveCallState?>(null)
    val activeSipCall: StateFlow<ActiveCallState?> = _activeSipCall.asStateFlow()

    val accountsFlow: Flow<List<SipAccount>> = sipAccountDao.observeAllAccounts().map { entities ->
        entities.map { entity -> entity.toDomain() }
    }

    fun initializeAndRegisterAll() {
        scope.launch {
            val accounts = sipAccountDao.getAllAccountsOnce()
            val anyEnabled = accounts.any { it.enabled }
            if (anyEnabled) {
                startSipForegroundService("Multi-SIP Keep-Alive Active")
            }
            accounts.forEach { entity ->
                if (entity.enabled) {
                    val password = secureStorage.getSipPassword(entity.id)
                    protocolEngine.startAccount(entity.toDomain(), password)
                } else {
                    _liveStatusOverrides.value += (entity.id to SipRegistrationStatus.DISABLED)
                }
            }
        }
    }

    fun registerAccount(account: SipAccount, password: String) {
        scope.launch {
            if (account.enabled) {
                startSipForegroundService("SIP Connected: ${account.displayName}")
                protocolEngine.startAccount(account, password)
            } else {
                protocolEngine.stopAccount(account.id)
                _liveStatusOverrides.value += (account.id to SipRegistrationStatus.DISABLED)
            }
        }
    }

    fun unregisterAccount(accountId: Long) {
        protocolEngine.stopAccount(accountId)
        _liveStatusOverrides.value += (accountId to SipRegistrationStatus.DISABLED)
    }

    suspend fun refreshBalance(account: SipAccount): SipBalanceInfo? {
        // 1) Try provider REST API JSON endpoint if configured
        if (account.balanceApiUrl.isNotBlank()) {
            val restBalance = fetchBalanceFromRest(account)
            if (restBalance != null) {
                persistBalance(account.id, restBalance)
                return restBalance
            }
        }
        // 2) Fallback: Query balance via SIP MESSAGE to provider
        if (account.enabled) {
            protocolEngine.queryBalanceViaSipMessage(account.id)
        }
        return account.balance
    }

    suspend fun refreshAllBalances() {
        sipAccountDao.getAllAccountsOnce().filter { it.enabled }.forEach { entity ->
            refreshBalance(entity.toDomain())
        }
    }

    private suspend fun fetchBalanceFromRest(account: SipAccount): SipBalanceInfo? {
        return runCatching {
            val resp = sipBalanceApi.fetchRawBalance(account.balanceApiUrl)
            if (!resp.isSuccessful) return@runCatching null
            val rawJson = resp.body()?.string()?.trim().orEmpty()
            if (rawJson.isEmpty()) return@runCatching null

            val adapter = moshi.adapter(GenericBalancePayload::class.java)
            val parsed = runCatching { adapter.fromJson(rawJson) }.getOrNull()
            val jsonObj = runCatching { JSONObject(rawJson) }.getOrNull()

            val numeric = parsed?.balance ?: parsed?.credit ?: parsed?.amount
                ?: jsonObj?.optDouble("balance")?.takeIf { !it.isNaN() }
                ?: jsonObj?.optDouble("credit")?.takeIf { !it.isNaN() }
                ?: Regex("""(\d+(?:\.\d{1,4})?)""").find(rawJson)?.groupValues?.getOrNull(1)?.toDoubleOrNull()

            val currency = parsed?.currency ?: jsonObj?.optString("currency")?.ifBlank { null } ?: "USD"
            val formatted = parsed?.formatted?.ifBlank { null }
                ?: if (numeric != null) "$currency %.2f".format(numeric) else rawJson.take(24)

            SipBalanceInfo(
                amountText = formatted,
                numericAmount = numeric,
                currency = currency,
                isLowBalance = numeric != null && numeric <= account.lowBalanceThreshold,
                lastUpdatedMillis = System.currentTimeMillis(),
                source = "REST API"
            )
        }.onFailure {
            Log.w(TAG, "Balance REST check failed for ${account.displayName}: ${it.message}")
        }.getOrNull()
    }

    private suspend fun persistBalance(accountId: Long, info: SipBalanceInfo) {
        val entity = sipAccountDao.getAccountById(accountId) ?: return
        sipAccountDao.updateAccount(
            entity.copy(
                lastBalanceText = info.amountText,
                lastBalanceNumeric = info.numericAmount,
                lastBalanceCurrency = info.currency,
                lastBalanceUpdatedMillis = info.lastUpdatedMillis
            )
        )
    }

    fun startOutgoingSipCall(account: SipAccount, number: String, contactName: String?): String? {
        startSipForegroundService("Calling $number via ${account.displayName}")
        val callId = protocolEngine.placeCall(account.id, number) ?: return null
        _activeSipCall.value = ActiveCallState(
            callId = callId,
            number = number,
            contactName = contactName,
            transport = CallTransport.SIP,
            routeLabel = account.displayName,
            sipAccountId = account.id,
            stage = ActiveCallStage.DIALING,
            isIncoming = false,
            isHdVoice = true
        )
        return callId
    }

    fun answerSipCall(callId: String) {
        protocolEngine.answerIncomingCall(callId)
        _activeSipCall.value = _activeSipCall.value?.copy(
            stage = ActiveCallStage.ACTIVE,
            connectedAtMillis = System.currentTimeMillis()
        )
    }

    fun hangupSipCall(callId: String) {
        protocolEngine.hangupCall(callId)
        _activeSipCall.value = null
    }

    fun setSipMuted(callId: String, muted: Boolean) {
        protocolEngine.setMuted(callId, muted)
        _activeSipCall.value = _activeSipCall.value?.copy(isMuted = muted)
    }

    fun setSipHold(callId: String, hold: Boolean) {
        protocolEngine.setHold(callId, hold)
        _activeSipCall.value = _activeSipCall.value?.copy(
            isHold = hold,
            stage = if (hold) ActiveCallStage.HOLDING else ActiveCallStage.ACTIVE
        )
    }

    fun sendSipDtmf(callId: String, digit: Char) {
        protocolEngine.sendDtmf(callId, digit)
    }

    fun sendSipInstantMessage(accountId: Long, destination: String, text: String): Boolean {
        return protocolEngine.sendSipMessage(accountId, destination, text)
    }

    private fun startSipForegroundService(statusText: String) {
        val intent = Intent(context, SipForegroundService::class.java).apply {
            putExtra(SipForegroundService.EXTRA_STATUS, statusText)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    // --- SipProtocolCallbacks ---

    override fun onRegistrationChanged(accountId: Long, status: SipRegistrationStatus, detail: String) {
        _liveStatusOverrides.value += (accountId to status)
        _statusDetails.value += (accountId to detail)
        scope.launch {
            val entity = sipAccountDao.getAccountById(accountId) ?: return@launch
            sipAccountDao.updateAccount(entity.copy(lastRegistrationStatus = status))
        }
    }

    override fun onIncomingCall(
        accountId: Long,
        callId: String,
        remoteUri: String,
        remoteSdpIp: String?,
        remoteRtpPort: Int
    ) {
        val cleanNumber = remoteUri.removePrefix("sip:").substringBefore("@")
        scope.launch {
            val accountName = sipAccountDao.getAccountById(accountId)?.displayName ?: "SIP"
            _activeSipCall.value = ActiveCallState(
                callId = callId,
                number = cleanNumber,
                contactName = null,
                transport = CallTransport.SIP,
                routeLabel = accountName,
                sipAccountId = accountId,
                stage = ActiveCallStage.RINGING_INCOMING,
                isIncoming = true,
                isHdVoice = true
            )
            _callEvents.emit(SipCallEvent.IncomingCall(callId, accountId, cleanNumber, accountName))
        }
    }

    override fun onOutgoingCallRinging(callId: String) {
        // Keep dialing/ringback state
    }

    override fun onCallConnected(callId: String, remoteSdpIp: String, remoteRtpPort: Int) {
        _activeSipCall.value = _activeSipCall.value?.copy(
            stage = ActiveCallStage.ACTIVE,
            connectedAtMillis = System.currentTimeMillis()
        )
        scope.launch { _callEvents.emit(SipCallEvent.CallConnected(callId)) }
    }

    override fun onCallEnded(callId: String, reason: String) {
        _activeSipCall.value = null
        scope.launch { _callEvents.emit(SipCallEvent.CallEnded(callId, reason)) }
    }

    override fun onIncomingMessage(accountId: Long, fromUri: String, body: String) {
        val sender = fromUri.removePrefix("sip:").substringBefore("@")
        val otp = extractOtp(body)
        scope.launch {
            messageDao.insertMessage(
                MessageEntity(
                    threadAddress = sender,
                    contactName = null,
                    body = body,
                    isOutgoing = false,
                    channel = MessageChannel.SIP_MESSAGE,
                    sipAccountId = accountId,
                    timestampMillis = System.currentTimeMillis(),
                    deliveryStatus = MessageDeliveryStatus.RECEIVED,
                    isRead = false,
                    extractedOtp = otp
                )
            )
        }
    }

    override fun onBalanceMessageDetected(accountId: Long, rawText: String) {
        scope.launch {
            val entity = sipAccountDao.getAccountById(accountId) ?: return@launch
            val numeric = Regex("""(\d+(?:\.\d{1,4})?)""").find(rawText)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            val currency = when {
                rawText.contains("EUR", true) || rawText.contains("€") -> "EUR"
                rawText.contains("GBP", true) || rawText.contains("£") -> "GBP"
                rawText.contains("BDT", true) || rawText.contains("৳") -> "BDT"
                else -> "USD"
            }
            val formatted = if (numeric != null) "$currency %.2f".format(numeric) else rawText.take(24)
            persistBalance(
                accountId,
                SipBalanceInfo(
                    amountText = formatted,
                    numericAmount = numeric,
                    currency = currency,
                    isLowBalance = numeric != null && numeric <= entity.lowBalanceThreshold,
                    lastUpdatedMillis = System.currentTimeMillis(),
                    source = "SIP MESSAGE"
                )
            )
        }
    }

    override fun onPcmAudioCaptured(callId: String, mixedPcm16Mono8k: ShortArray) {
        smartCallRecorder.appendSipPcmFrame(callId, mixedPcm16Mono8k)
    }

    private fun SipAccountEntity.toDomain(): SipAccount {
        val liveStatus = _liveStatusOverrides.value[id] ?: lastRegistrationStatus
        val detail = _statusDetails.value[id] ?: ""
        val balanceInfo = lastBalanceText?.let {
            SipBalanceInfo(
                amountText = it,
                numericAmount = lastBalanceNumeric,
                currency = lastBalanceCurrency,
                isLowBalance = lastBalanceNumeric != null && lastBalanceNumeric <= lowBalanceThreshold,
                lastUpdatedMillis = lastBalanceUpdatedMillis,
                source = "Cached"
            )
        }
        return SipAccount(
            id = id,
            displayName = displayName,
            username = username,
            domain = domain,
            port = port,
            transport = transport,
            enabled = enabled,
            balanceApiUrl = balanceApiUrl,
            lowBalanceThreshold = lowBalanceThreshold,
            registrationStatus = liveStatus,
            statusDetail = detail,
            balance = balanceInfo
        )
    }

    companion object {
        private const val TAG = "SipEngineManager"
        fun extractOtp(text: String): String? {
            val hasKeyword = Regex("""\b(otp|code|pin|verify|verification|passcode)\b""", RegexOption.IGNORE_CASE)
                .containsMatchIn(text)
            if (!hasKeyword) return null
            return Regex("""\b(\d{4,8})\b""").find(text)?.groupValues?.getOrNull(1)
        }
    }
}
