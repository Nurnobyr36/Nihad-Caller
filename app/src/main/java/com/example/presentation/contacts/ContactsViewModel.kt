package com.example.presentation.contacts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.CallRepository
import com.example.data.repository.SipRepository
import com.example.domain.model.BlockedNumber
import com.example.domain.model.CallTransport
import com.example.domain.model.ContactItem
import com.example.domain.model.SipAccount
import com.example.domain.model.SpeedDialEntry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ContactsUiState(
    val query: String = "",
    val contacts: List<ContactItem> = emptyList(),
    val speedDials: List<SpeedDialEntry> = emptyList(),
    val blockedNumbers: List<BlockedNumber> = emptyList(),
    val sipAccounts: List<SipAccount> = emptyList()
)

@HiltViewModel
class ContactsViewModel @Inject constructor(
    private val callRepository: CallRepository,
    private val sipRepository: SipRepository
) : ViewModel() {

    private val _query = MutableStateFlow("")
    private val _contacts = MutableStateFlow<List<ContactItem>>(emptyList())

    val uiState: StateFlow<ContactsUiState> = combine(
        _query,
        _contacts,
        callRepository.speedDialsFlow,
        callRepository.blockedNumbersFlow,
        sipRepository.accountsFlow
    ) { q, contacts, speedDials, blocked, sips ->
        val filtered = if (q.isBlank()) contacts else contacts.filter { c ->
            c.name.contains(q, ignoreCase = true) ||
                c.phoneNumbers.any { it.contains(q) } ||
                c.t9Key.contains(q)
        }
        ContactsUiState(q, filtered, speedDials, blocked, sips)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ContactsUiState())

    init {
        loadContacts()
    }

    fun loadContacts() {
        viewModelScope.launch {
            _contacts.value = callRepository.loadDeviceContacts()
        }
    }

    fun setQuery(q: String) {
        _query.value = q
    }

    fun callContact(number: String, name: String, transport: CallTransport, sipAccountId: Long? = null) {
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
}
