package com.example.presentation.contacts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.prefs.AppPreferences
import com.example.data.local.prefs.UserSettings
import com.example.data.repository.CallRepository
import com.example.data.repository.SipRepository
import com.example.domain.model.BlockedNumber
import com.example.domain.model.CallTransport
import com.example.domain.model.ContactItem
import com.example.domain.model.SipAccount
import com.example.domain.model.SpeedDialEntry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ContactsUiState(
    val query: String = "",
    val contacts: List<ContactItem> = emptyList(),
    val speedDials: List<SpeedDialEntry> = emptyList(),
    val blockedNumbers: List<BlockedNumber> = emptyList(),
    val sipAccounts: List<SipAccount> = emptyList(),
    val defaultTransport: CallTransport = CallTransport.SIM_1,
    val defaultSipAccountId: Long? = null,
    val callerIdDirectory: List<com.example.domain.model.CallerIdProfile> = emptyList(),
    val matchedCallerIds: List<com.example.domain.model.CallerIdProfile> = emptyList(),
    val liveQueryLookup: com.example.domain.model.CallerIdProfile? = null,
    val autoBlockSpamEnabled: Boolean = true
)

@HiltViewModel
class ContactsViewModel @Inject constructor(
    private val callRepository: CallRepository,
    private val sipRepository: SipRepository,
    private val callerIdRepository: com.example.data.repository.CallerIdRepository,
    private val appPreferences: AppPreferences
) : ViewModel() {

    private val _query = MutableStateFlow("")

    val uiState: StateFlow<ContactsUiState> = combine(
        _query,
        callRepository.contactsFlow,
        callRepository.speedDialsFlow,
        callRepository.blockedNumbersFlow,
        sipRepository.accountsFlow,
        appPreferences.settingsFlow,
        callerIdRepository.directoryFlow
    ) { arr ->
        val q = arr[0] as String
        @Suppress("UNCHECKED_CAST")
        val contacts = arr[1] as List<ContactItem>
        @Suppress("UNCHECKED_CAST")
        val speedDials = arr[2] as List<SpeedDialEntry>
        @Suppress("UNCHECKED_CAST")
        val blocked = arr[3] as List<BlockedNumber>
        @Suppress("UNCHECKED_CAST")
        val sips = arr[4] as List<SipAccount>
        val settings = arr[5] as UserSettings
        @Suppress("UNCHECKED_CAST")
        val directory = arr[6] as List<com.example.domain.model.CallerIdProfile>

        val filtered = if (q.isBlank()) contacts else contacts.filter { c ->
            c.name.contains(q, ignoreCase = true) ||
                c.phoneNumbers.any { it.contains(q) } ||
                c.t9Key.contains(q)
        }
        val cleanQ = q.trim()
        val matchedDir = if (cleanQ.isBlank()) {
            directory.take(6)
        } else {
            directory.filter { d ->
                d.name.contains(cleanQ, ignoreCase = true) ||
                    d.displayNumber.contains(cleanQ) ||
                    d.normalizedNumber.contains(cleanQ) ||
                    d.operatorOrRegion.contains(cleanQ, ignoreCase = true)
            }
        }
        val liveLookup = if (cleanQ.length >= 3 && cleanQ.any { it.isDigit() }) {
            matchedDir.firstOrNull() ?: com.example.domain.model.CallerIdProfile(
                normalizedNumber = com.example.data.repository.CallerIdRepository.normalizeNumber(cleanQ),
                displayNumber = cleanQ,
                name = callerIdRepository.detectOperatorAndRegion(cleanQ),
                operatorOrRegion = callerIdRepository.detectOperatorAndRegion(cleanQ)
            )
        } else null

        ContactsUiState(
            query = q,
            contacts = filtered,
            speedDials = speedDials,
            blockedNumbers = blocked,
            sipAccounts = sips,
            defaultTransport = settings.defaultCallTransport,
            defaultSipAccountId = settings.defaultSipAccountId ?: sips.firstOrNull { it.enabled }?.id,
            callerIdDirectory = directory,
            matchedCallerIds = matchedDir,
            liveQueryLookup = liveLookup,
            autoBlockSpamEnabled = settings.autoBlockSpamEnabled
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ContactsUiState())

    init {
        viewModelScope.launch {
            callRepository.loadDeviceContacts(forceRefresh = false)
        }
    }

    fun loadContacts() {
        viewModelScope.launch {
            callRepository.loadDeviceContacts(forceRefresh = true)
        }
    }

    fun setQuery(q: String) {
        _query.value = q
    }

    fun callContact(number: String, name: String, transport: CallTransport, sipAccountId: Long? = null) {
        if (number.isBlank()) return
        viewModelScope.launch {
            callRepository.placeSmartCall(number, name, transport, sipAccountId)
        }
    }

    fun assignSpeedDial(digit: Int, name: String, number: String, transport: CallTransport, sipId: Long? = null) {
        viewModelScope.launch {
            callRepository.setSpeedDial(SpeedDialEntry(digit, name, number, transport, sipId))
        }
    }

    fun removeSpeedDial(digit: Int) {
        viewModelScope.launch { callRepository.deleteSpeedDial(digit) }
    }

    fun blockNumber(number: String, reason: String) {
        viewModelScope.launch { callRepository.blockNumber(number, reason, true) }
    }

    fun unblockNumber(number: String) {
        viewModelScope.launch { callRepository.unblockNumber(number) }
    }

    fun setAutoBlockSpam(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setAutoBlockSpamEnabled(enabled) }
    }

    fun saveCallerIdTag(
        number: String,
        name: String,
        category: com.example.domain.model.CallerIdCategory,
        isSpam: Boolean,
        alsoBlock: Boolean
    ) {
        viewModelScope.launch {
            callerIdRepository.tagOrReportCaller(
                rawNumber = number,
                name = name,
                category = category,
                isSpam = isSpam,
                alsoBlock = alsoBlock
            )
        }
    }
}
