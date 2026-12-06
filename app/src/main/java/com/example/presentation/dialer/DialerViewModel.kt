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
import com.example.domain.model.SipRegistrationStatus
import com.example.domain.model.SpeedDialEntry
import com.example.service.telecom.CallStateOrchestrator
import com.example.service.telecom.DualSimHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

import android.content.Context
import com.example.data.local.prefs.CallerNotesStore
import com.example.domain.model.CallDirection
import com.example.domain.model.CallLogFilter
import com.example.domain.model.PostCallSummary
import com.example.service.telecom.CallReminderWorker
import dagger.hilt.android.qualifiers.ApplicationContext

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
    val statusBanner: String? = null,
    val liveCallerId: com.example.domain.model.CallerIdProfile? = null,
    val selectedLogFilter: CallLogFilter = CallLogFilter.ALL,
    val postCallSummary: PostCallSummary? = null,
    val liveStickyNote: String? = null
)

@HiltViewModel
class DialerViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val callRepository: CallRepository,
    private val sipRepository: SipRepository,
    private val dualSimHelper: DualSimHelper,
    private val appPreferences: AppPreferences,
    private val orchestrator: CallStateOrchestrator,
    private val callerIdRepository: com.example.data.repository.CallerIdRepository,
    private val callerNotesStore: CallerNotesStore
) : ViewModel() {

    val activeCall: StateFlow<com.example.domain.model.ActiveCallState?> = orchestrator.activeCall

    fun openActiveCallScreen() = orchestrator.launchInCallActivity()
    fun toggleActiveCallMute() = orchestrator.toggleMute()
    fun hangupActiveCall() = orchestrator.endOrRejectCall()

    private val _dialedNumber = MutableStateFlow("")
    private val _selectedTransport = MutableStateFlow(CallTransport.SIM_1)
    private val _selectedSipId = MutableStateFlow<Long?>(null)
    private val _isRefreshingBalance = MutableStateFlow(false)
    private val _keypadExpanded = MutableStateFlow(true)
    private val _statusBanner = MutableStateFlow<String?>(null)
    private val _liveCallerId = MutableStateFlow<com.example.domain.model.CallerIdProfile?>(null)
    private val _selectedLogFilter = MutableStateFlow(CallLogFilter.ALL)
    private val _rolesTick = MutableStateFlow(0)

    private val baseInputs = combine(
        _dialedNumber,
        _selectedTransport,
        _selectedSipId,
        callRepository.contactsFlow,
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
        _statusBanner,
        _liveCallerId,
        _selectedLogFilter,
        orchestrator.lastEndedCallSummary,
        callerNotesStore.notesMap,
        _rolesTick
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
        val liveCid = arr[7] as com.example.domain.model.CallerIdProfile?
        val logFilter = arr[8] as CallLogFilter
        val postCall = arr[9] as PostCallSummary?
        @Suppress("UNCHECKED_CAST")
        val notesMap = arr[10] as Map<String, String>

        val query = inputs.num
        val matchedContacts = if (query.isBlank()) {
            emptyList()
        } else {
            inputs.contacts.filter { c ->
                c.t9Key.contains(query) ||
                    c.name.contains(query, ignoreCase = true) ||
                    c.phoneNumbers.any { it.replace(NON_DIGIT_PLUS_REGEX, "").contains(query) }
            }.take(8)
        }
        val queryFilteredLogs = if (query.isBlank()) {
            logs
        } else {
            logs.filter { log ->
                log.number.contains(query) ||
                    (log.contactName?.contains(query, ignoreCase = true) == true) ||
                    (log.contactName?.let { CallRepository.toT9Digits(it).contains(query) } == true)
            }
        }
        val matchedLogs = when (logFilter) {
            CallLogFilter.ALL -> queryFilteredLogs
            CallLogFilter.MISSED -> queryFilteredLogs.filter {
                it.direction == CallDirection.MISSED ||
                    it.direction == CallDirection.REJECTED ||
                    it.direction == CallDirection.BLOCKED
            }
            CallLogFilter.SIP -> queryFilteredLogs.filter { it.transport == CallTransport.SIP }
            CallLogFilter.SPAM -> queryFilteredLogs.filter { it.isSpam || it.callerIdProfile?.isSpam == true }
            CallLogFilter.RECORDED -> queryFilteredLogs.filter { it.hasRecording }
        }

        val resolvedSipId = inputs.sipId ?: sips.firstOrNull { it.enabled }?.id
        val normQuery = com.example.data.repository.CallerIdRepository.normalizeNumber(query)
        val liveNote = if (normQuery.length >= 3) {
            notesMap[normQuery] ?: if (normQuery.length >= 11) notesMap[normQuery.takeLast(11)] else null
        } else null

        DialerUiState(
            dialedNumber = inputs.num,
            selectedTransport = inputs.tr,
            selectedSipAccountId = resolvedSipId,
            simSlots = sims,
            sipAccounts = sips,
            callLogs = logs,
            matchingContacts = matchedContacts,
            matchingRecents = matchedLogs.take(150),
            speedDials = speedDials,
            isRefreshingBalance = refreshing,
            isDefaultDialer = dualSimHelper.isDefaultDialer(),
            keypadExpanded = inputs.expanded,
            statusBanner = banner,
            liveCallerId = liveCid,
            selectedLogFilter = logFilter,
            postCallSummary = postCall,
            liveStickyNote = liveNote
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DialerUiState())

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
        viewModelScope.launch {
            orchestrator.callStatusEvents.collect { msg ->
                _statusBanner.value = msg
            }
        }
        viewModelScope.launch {
            combine(_dialedNumber, callRepository.contactsFlow, callerIdRepository.directoryFlow) { num, contacts, _ ->
                num to contacts
            }.collect { (num, contacts) ->
                if (num.trim().length >= 3) {
                    _liveCallerId.value = callerIdRepository.lookupNumber(num, contacts)
                } else {
                    _liveCallerId.value = null
                }
            }
        }
    }

    fun saveCallerIdTag(
        number: String,
        name: String,
        category: com.example.domain.model.CallerIdCategory,
        isSpam: Boolean,
        alsoBlock: Boolean
    ) {
        viewModelScope.launch {
            val saved = callerIdRepository.tagOrReportCaller(
                rawNumber = number,
                name = name,
                category = category,
                isSpam = isSpam,
                alsoBlock = alsoBlock
            )
            if (_dialedNumber.value.isNotBlank()) {
                _liveCallerId.value = saved
            }
            _statusBanner.value = if (isSpam) {
                "Reported ${saved.displayNumber} as ${category.label}"
            } else {
                "Saved Caller ID: ${saved.name} (${category.label})"
            }
        }
    }

    fun refreshDeviceData() {
        _rolesTick.value += 1
        dualSimHelper.refreshSimSlots()
        viewModelScope.launch {
            callRepository.loadDeviceContacts(forceRefresh = true)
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
        if (state.selectedTransport == CallTransport.SIP) {
            val activeSip = state.sipAccounts.firstOrNull { it.id == state.selectedSipAccountId }
                ?: state.sipAccounts.firstOrNull { it.enabled }
            if (activeSip == null) {
                _statusBanner.value = "No active SIP account. Tap AmarIP Login to connect."
                return
            }
            if (activeSip.registrationStatus == SipRegistrationStatus.FAILED) {
                _statusBanner.value = "${activeSip.displayName} not connected (${activeSip.statusDetail}). Fix SIP Login first."
                return
            }
        }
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

    fun setLogFilter(filter: CallLogFilter) {
        _selectedLogFilter.value = filter
    }

    fun dismissPostCallSummary() {
        orchestrator.dismissPostCallSummary()
    }

    fun saveStickyNote(number: String, note: String) {
        callerNotesStore.saveNote(number, note)
        _statusBanner.value = if (note.isBlank()) "Removed sticky note for $number" else "Sticky note saved for $number"
    }

    fun getStickyNote(number: String): String = callerNotesStore.getNote(number).orEmpty()

    fun scheduleCallReminder(number: String, name: String?, note: String, delayMinutes: Long) {
        CallReminderWorker.schedule(appContext, number, name, note, delayMinutes)
        _statusBanner.value = "Call reminder set for $number in ${delayMinutes} min"
    }

    fun scheduleFakeCall(callerName: String, callerNumber: String, delaySeconds: Int) {
        orchestrator.scheduleFakeIncomingCall(callerName, callerNumber, delaySeconds)
    }

    fun dialUssdCode(code: String) {
        val clean = code.trim()
        if (clean.isEmpty()) return
        val slot = if (uiState.value.selectedTransport == CallTransport.SIM_2) 1 else 0
        val ok = dualSimHelper.placeSimCall(clean, slot)
        if (!ok) {
            _statusBanner.value = "Unable to dial USSD $clean. Check Phone permission."
        }
    }

    fun showBanner(message: String) {
        _statusBanner.value = message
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

    companion object {
        private val NON_DIGIT_PLUS_REGEX = Regex("[^0-9+]")
    }
}
