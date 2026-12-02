package com.example.presentation.messages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.MessagingRepository
import com.example.data.repository.SipRepository
import com.example.domain.model.MessageChannel
import com.example.domain.model.MessageItem
import com.example.domain.model.MessageThread
import com.example.domain.model.SimSlotInfo
import com.example.domain.model.SipAccount
import com.example.service.telecom.DualSimHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MessagesUiState(
    val searchQuery: String = "",
    val threads: List<MessageThread> = emptyList(),
    val simSlots: List<SimSlotInfo> = emptyList(),
    val sipAccounts: List<SipAccount> = emptyList(),
    val isDefaultSmsApp: Boolean = false
)

@HiltViewModel
class MessagesViewModel @Inject constructor(
    private val messagingRepository: MessagingRepository,
    private val sipRepository: SipRepository,
    private val dualSimHelper: DualSimHelper
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")

    val uiState: StateFlow<MessagesUiState> = combine(
        _searchQuery,
        messagingRepository.threadsFlow,
        dualSimHelper.simSlots,
        sipRepository.accountsFlow
    ) { q, threads, sims, sips ->
        val filtered = if (q.isBlank()) threads else threads.filter { t ->
            t.threadAddress.contains(q, ignoreCase = true) ||
                (t.contactName?.contains(q, ignoreCase = true) == true) ||
                t.lastMessage.contains(q, ignoreCase = true)
        }
        MessagesUiState(
            searchQuery = q,
            threads = filtered,
            simSlots = sims,
            sipAccounts = sips,
            isDefaultSmsApp = dualSimHelper.isDefaultSmsApp()
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MessagesUiState())

    init {
        viewModelScope.launch { messagingRepository.syncSystemSms() }
    }

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun observeThread(address: String): Flow<List<MessageItem>> =
        messagingRepository.observeThread(address)

    fun markThreadRead(address: String) {
        viewModelScope.launch { messagingRepository.markThreadRead(address) }
    }

    fun sendMessage(
        address: String,
        contactName: String?,
        body: String,
        channel: MessageChannel,
        sipAccountId: Long?
    ) {
        viewModelScope.launch {
            messagingRepository.sendMessage(address, contactName, body, channel, sipAccountId)
        }
    }
}
