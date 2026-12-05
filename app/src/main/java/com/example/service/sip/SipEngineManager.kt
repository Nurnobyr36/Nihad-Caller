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
import kotlinx.coroutines.flow.combine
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

    data class OutgoingRinging(
        val callId: String,
        val hasEarlyMedia: Boolean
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

    val accountsFlow: Flow<List<SipAccount>> = combine(
        sipAccountDao.observeAllAccounts(),
        _liveStatusOverrides,
        _statusDetails
    ) { entities, overrides, details ->
        entities.map { entity -> entity.toDomain(overrides, details) }
    }

    init {
        registerNetworkChangeReconnect()
    }

    private fun registerNetworkChangeReconnect() {
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager ?: return
            cm.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) {
                    scope.launch {
                        kotlinx.coroutines.delay(1200L)
                        val accounts = sipAccountDao.getAllAccountsOnce()
                        if (accounts.any { it.enabled }) {
                            initializeAndRegisterAll(
                                allowForegroundService = (_activeSipCall.value != null),
                                preserveActiveCalls = true
                            )
                        }
                    }
                }
            })
        }
    }

    fun initializeAndRegisterAll(
        allowForegroundService: Boolean = true,
        preserveActiveCalls: Boolean = true,
        onComplete: (() -> Unit)? = null
    ) {
        scope.launch {
            try {
                val accounts = sipAccountDao.getAllAccountsOnce()
                val anyEnabled = accounts.any { it.enabled }
                val inCall = _activeSipCall.value != null
                if (anyEnabled && (allowForegroundService || inCall)) {
                    startSipForegroundService(
                        statusText = if (inCall) "Active SIP VoIP Call" else "Multi-SIP Keep-Alive Active",
                        isInCall = inCall
                    )
                }
                accounts.forEach { entity ->
                    if (entity.enabled) {
                        val password = secureStorage.getSipPassword(entity.id)
                        protocolEngine.startAccount(
                            entity.toDomain(),
                            password,
                            preserveActiveCalls = preserveActiveCalls
                        )
                    } else {
                        _liveStatusOverrides.value += (entity.id to SipRegistrationStatus.DISABLED)
                    }
                }
            } finally {
                onComplete?.invoke()
            }
        }
    }

    fun ensureForegroundServiceIfEnabled() {
        scope.launch {
            val anyEnabled = sipAccountDao.getAllAccountsOnce().any { it.enabled }
            if (anyEnabled) {
                val inCall = _activeSipCall.value != null
                startSipForegroundService(
                    statusText = if (inCall) "Active SIP VoIP Call" else "Multi-SIP Keep-Alive Active",
                    isInCall = inCall
                )
            }
        }
    }

    fun registerAccount(account: SipAccount, password: String) {
        scope.launch {
            if (account.enabled) {
                startSipForegroundService("SIP Connected: ${account.displayName}", isInCall = false)
                protocolEngine.startAccount(account, password, preserveActiveCalls = true)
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
        startSipForegroundService("Calling $number via ${account.displayName}", isInCall = true)
        if (!protocolEngine.hasActiveSession(account.id)) {
            val pwd = secureStorage.getSipPassword(account.id)
            protocolEngine.startAccount(account.copy(enabled = true), pwd, preserveActiveCalls = true)
        }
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

    private fun startSipForegroundService(statusText: String, isInCall: Boolean = false) {
        val intent = Intent(context, SipForegroundService::class.java).apply {
            putExtra(SipForegroundService.EXTRA_STATUS, statusText)
            putExtra(SipForegroundService.EXTRA_IS_IN_CALL, isInCall)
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
        val cleanNumber = remoteUri
            .trim()
            .removePrefix("<")
            .removeSuffix(">")
            .replace(Regex("^(sips?|tel):", RegexOption.IGNORE_CASE), "")
            .substringBefore("@")
            .substringBefore(";")
            .trim()
            .ifBlank { "Unknown Number" }
        scope.launch {
            val accountName = sipAccountDao.getAccountById(accountId)?.displayName ?: "SIP"
            startSipForegroundService("Incoming call · $accountName", isInCall = true)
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

    override fun onOutgoingCallRinging(callId: String, hasEarlyMedia: Boolean) {
        scope.launch {
            _callEvents.emit(SipCallEvent.OutgoingRinging(callId, hasEarlyMedia))
        }
    }

    override fun onCallConnected(callId: String, remoteSdpIp: String, remoteRtpPort: Int) {
        _activeSipCall.value = _activeSipCall.value?.copy(
            stage = ActiveCallStage.ACTIVE,
            connectedAtMillis = System.currentTimeMillis()
        )
        startSipForegroundService("Active SIP VoIP Call", isInCall = true)
        scope.launch { _callEvents.emit(SipCallEvent.CallConnected(callId)) }
    }

    override fun onCallEnded(callId: String, reason: String) {
        _activeSipCall.value = null
        scope.launch {
            _callEvents.emit(SipCallEvent.CallEnded(callId, reason))
            val anyEnabled = sipAccountDao.getAllAccountsOnce().any { it.enabled }
            if (!anyEnabled) {
                runCatching { context.stopService(Intent(context, SipForegroundService::class.java)) }
            }
        }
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
            com.example.service.sms.MessageNotificationHelper.showIncomingMessageNotification(
                context = context,
                sender = sender,
                body = body,
                channel = MessageChannel.SIP_MESSAGE,
                otp = otp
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

    private fun SipAccountEntity.toDomain(
        overrides: Map<Long, SipRegistrationStatus> = _liveStatusOverrides.value,
        details: Map<Long, String> = _statusDetails.value
    ): SipAccount {
        val liveStatus = overrides[id] ?: lastRegistrationStatus
        val detail = details[id] ?: ""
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
