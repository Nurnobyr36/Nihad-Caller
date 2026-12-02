package com.example.presentation.dialer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.prefs.AppPreferences
import com.example.data.repository.CallRepository
import com.example.data.repository.SipRepository
import com.example.domain.model.CallLogItem
import com.example.domain.model.CallTransport
import com.example.domain.model.ContactItem
import com.example.domain.model.SimSlotInfo
import com.example.domain.model.SipAccount
import com.example.domain.model.SpeedDialEntry
import com.example.service.telecom.DualSimHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DialerUiState(
    val dialedNumber: String = "",
    val selectedTransport: CallTransport = CallTransport.SIM_1,
    val selectedSipAccountId: Long? = null,
    val simSlots: List<SimSlotInfo> = emptyList(),
    val sipAccounts: List<SipAccount> = emptyList(),
    val callLogs: List<CallLogItem> = emptyList(),
    val matchingContacts: List<ContactItem> = emptyList(),
    val matchingRecents: List<CallLogItem> = emptyList(),
    val speedDials: List<SpeedDialEntry> = emptyList(),
    val isRefreshingBalance: Boolean = false,
    val isDefaultDialer: Boolean = false,
    val keypadExpanded: Boolean = true,
    val statusBanner: String? = null
)

@HiltViewModel
class DialerViewModel @Inject constructor(
    private val callRepository: CallRepository,
    private val sipRepository: SipRepository,
    private val dualSimHelper: DualSimHelper,
    private val appPreferences: AppPreferences
) : ViewModel() {

    private val _dialedNumber = MutableStateFlow("")
    private val _selectedTransport = MutableStateFlow(CallTransport.SIM_1)
    private val _selectedSipId = MutableStateFlow<Long?>(null)
    private val _contacts = MutableStateFlow<List<ContactItem>>(emptyList())
    private val _isRefreshingBalance = MutableStateFlow(false)
    private val _keypadExpanded = MutableStateFlow(true)
    private val _statusBanner = MutableStateFlow<String?>(null)

    private val baseInputs = combine(
        _dialedNumber,
        _selectedTransport,
        _selectedSipId,
        _contacts,
        _keypadExpanded
    ) { num, tr, sipId, contacts, expanded ->
        Inputs(num, tr, sipId, contacts, expanded)
    }

    val uiState: StateFlow<DialerUiState> = combine(
        baseInputs,
        dualSimHelper.simSlots,
        sipRepository.accountsFlow,
        callRepository.callLogsFlow,
        callRepository.speedDialsFlow,
        _isRefreshingBalance,
        _statusBanner
    ) { arr ->
        val inputs = arr[0] as Inputs
        @Suppress("UNCHECKED_CAST")
        val sims = arr[1] as List<SimSlotInfo>
        @Suppress("UNCHECKED_CAST")
        val sips = arr[2] as List<SipAccount>
        @Suppress("UNCHECKED_CAST")
        val logs = arr[3] as List<CallLogItem>
        @Suppress("UNCHECKED_CAST")
        val speedDials = arr[4] as List<SpeedDialEntry>
        val refreshing = arr[5] as Boolean
        val banner = arr[6] as String?

        val query = inputs.num
        val matchedContacts = if (query.isBlank()) {
            emptyList()
        } else {
            inputs.contacts.filter { c ->
                c.t9Key.contains(query) ||
                    c.name.contains(query, ignoreCase = true) ||
                    c.phoneNumbers.any { it.replace(Regex("[^0-9+]"), "").contains(query) }
            }.take(8)
        }
        val matchedLogs = if (query.isBlank()) {
            logs
        } else {
            logs.filter { log ->
                log.number.contains(query) ||
                    (log.contactName?.contains(query, ignoreCase = true) == true) ||
                    (log.contactName?.let { CallRepository.toT9Digits(it).contains(query) } == true)
            }
        }

        val resolvedSipId = inputs.sipId ?: sips.firstOrNull { it.enabled }?.id

        DialerUiState(
            dialedNumber = inputs.num,
            selectedTransport = inputs.tr,
            selectedSipAccountId = resolvedSipId,
            simSlots = sims,
            sipAccounts = sips,
            callLogs = logs,
            matchingContacts = matchedContacts,
            matchingRecents = matchedLogs,
            speedDials = speedDials,
            isRefreshingBalance = refreshing,
            isDefaultDialer = dualSimHelper.isDefaultDialer(),
            keypadExpanded = inputs.expanded,
            statusBanner = banner
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DialerUiState())

    init {
        refreshDeviceData()
        viewModelScope.launch {
            appPreferences.settingsFlow.collect { settings ->
                _selectedTransport.value = settings.defaultCallTransport
                if (settings.defaultSipAccountId != null) {
                    _selectedSipId.value = settings.defaultSipAccountId
                }
            }
        }
    }

    fun refreshDeviceData() {
        dualSimHelper.refreshSimSlots()
        viewModelScope.launch {
            _contacts.value = callRepository.loadDeviceContacts()
            callRepository.syncSystemCallLogs()
        }
    }

    fun appendDigit(digit: String) {
        _dialedNumber.value += digit
    }

    fun setNumber(number: String) {
        _dialedNumber.value = number
    }

    fun backspace() {
        val current = _dialedNumber.value
        if (current.isNotEmpty()) {
            _dialedNumber.value = current.dropLast(1)
        }
    }

    fun clearDigits() {
        _dialedNumber.value = ""
    }

    fun toggleKeypad() {
        _keypadExpanded.value = !_keypadExpanded.value
    }

    fun selectRoute(transport: CallTransport, sipAccountId: Long? = null) {
        _selectedTransport.value = transport
        if (sipAccountId != null) _selectedSipId.value = sipAccountId
        viewModelScope.launch {
            appPreferences.setDefaultCallRoute(transport, sipAccountId)
        }
    }

    fun refreshBalances() {
        viewModelScope.launch {
            _isRefreshingBalance.value = true
            sipRepository.refreshAllBalances()
            _isRefreshingBalance.value = false
        }
    }

    fun placeCall(numberOverride: String? = null, contactName: String? = null) {
        val target = (numberOverride ?: _dialedNumber.value).trim()
        if (target.isEmpty()) return
        val state = uiState.value
        viewModelScope.launch {
            val ok = callRepository.placeSmartCall(
                number = target,
                contactName = contactName,
                selectedTransport = state.selectedTransport,
                selectedSipAccountId = state.selectedSipAccountId
            )
            if (!ok) {
                _statusBanner.value = "Could not start call. Check phone permissions or SIP registration."
            }
        }
    }

    fun triggerSpeedDial(digit: Int) {
        val entry = uiState.value.speedDials.firstOrNull { it.digit == digit } ?: return
        viewModelScope.launch {
            callRepository.placeSmartCall(
                number = entry.number,
                contactName = entry.name,
                selectedTransport = entry.preferredTransport,
                selectedSipAccountId = entry.preferredSipAccountId ?: uiState.value.selectedSipAccountId
            )
        }
    }

    fun blockNumber(number: String) {
        viewModelScope.launch {
            callRepository.blockNumber(number)
            _statusBanner.value = "Blocked $number"
        }
    }

    fun deleteCallLog(id: Long) {
        viewModelScope.launch { callRepository.deleteCallLog(id) }
    }

    fun getSipPassword(accountId: Long): String = sipRepository.getPasswordForAccount(accountId)

    fun connectAmarIpAccount(
        existingId: Long,
        displayName: String,
        username: String,
        password: String,
        domain: String,
        port: Int,
        transport: com.example.domain.model.SipTransport,
        balanceUrl: String,
        setAsDefaultRoute: Boolean
    ) {
        viewModelScope.launch {
            val savedId = sipRepository.saveAccount(
                id = existingId,
                displayName = displayName,
                username = username,
                password = password,
                domain = domain,
                port = port,
                transport = transport,
                enabled = true,
                balanceApiUrl = balanceUrl,
                lowBalanceThreshold = 2.0
            )
            if (setAsDefaultRoute) {
                selectRoute(CallTransport.SIP, savedId)
            }
            _statusBanner.value = "Connecting $displayName ($username@$domain)..."
        }
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    private data class Inputs(
        val num: String,
        val tr: CallTransport,
        val sipId: Long?,
        val contacts: List<ContactItem>,
        val expanded: Boolean
    )
}
