package com.example.presentation.messages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.prefs.AppPreferences
import com.example.data.repository.CallRepository
import com.example.data.repository.MessagingRepository
import com.example.data.repository.SipRepository
import com.example.domain.model.MessageChannel
import com.example.domain.model.MessageItem
import com.example.domain.model.MessageThread
import com.example.domain.model.SimSlotInfo
import com.example.domain.model.SipAccount
import com.example.domain.model.SmsCategoryFilter
import com.example.service.telecom.DualSimHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MessagesUiState(
    val searchQuery: String = "",
    val selectedCategory: SmsCategoryFilter = SmsCategoryFilter.ALL,
    val threads: List<MessageThread> = emptyList(),
    val simSlots: List<SimSlotInfo> = emptyList(),
    val sipAccounts: List<SipAccount> = emptyList(),
    val isDefaultSmsApp: Boolean = false,
    val statusMessage: String? = null
)

@HiltViewModel
class MessagesViewModel @Inject constructor(
    private val messagingRepository: MessagingRepository,
    private val callRepository: CallRepository,
    private val sipRepository: SipRepository,
    private val appPreferences: AppPreferences,
    private val dualSimHelper: DualSimHelper
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private val _selectedCategory = MutableStateFlow(SmsCategoryFilter.ALL)
    private val _refreshTick = MutableStateFlow(0)
    private val _statusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<MessagesUiState> = combine(
        _searchQuery,
        _selectedCategory,
        messagingRepository.threadsFlow,
        dualSimHelper.simSlots,
        sipRepository.accountsFlow,
        _refreshTick,
        _statusMessage
    ) { arr ->
        val q = arr[0] as String
        val category = arr[1] as SmsCategoryFilter
        @Suppress("UNCHECKED_CAST")
        val threads = arr[2] as List<MessageThread>
        @Suppress("UNCHECKED_CAST")
        val sims = arr[3] as List<SimSlotInfo>
        @Suppress("UNCHECKED_CAST")
        val sips = arr[4] as List<SipAccount>
        val statusMsg = arr[6] as String?

        val categoryFiltered = when (category) {
            SmsCategoryFilter.ALL -> threads
            SmsCategoryFilter.OTP -> threads.filter { isOtpThread(it) }
            SmsCategoryFilter.PROMO -> threads.filter { !isOtpThread(it) && isPromoThread(it) }
            SmsCategoryFilter.PERSONAL -> threads.filter { !isOtpThread(it) && !isPromoThread(it) }
        }
        val filtered = if (q.isBlank()) categoryFiltered else categoryFiltered.filter { t ->
            t.threadAddress.contains(q, ignoreCase = true) ||
                (t.contactName?.contains(q, ignoreCase = true) == true) ||
                t.lastMessage.contains(q, ignoreCase = true)
        }
        MessagesUiState(
            searchQuery = q,
            selectedCategory = category,
            threads = filtered,
            simSlots = sims,
            sipAccounts = sips,
            isDefaultSmsApp = dualSimHelper.isDefaultSmsApp(),
            statusMessage = statusMsg
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MessagesUiState())

    init {
        syncMessages()
    }

    fun syncMessages() {
        _refreshTick.value += 1
        viewModelScope.launch { messagingRepository.syncSystemSms() }
    }

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun setCategoryFilter(filter: SmsCategoryFilter) {
        _selectedCategory.value = filter
    }

    fun cleanupOldOtps() {
        viewModelScope.launch {
            val removed = messagingRepository.cleanupOldOtps(olderThanHours = 24L)
            _statusMessage.value = if (removed > 0) {
                "$removed টি পুরোনো OTP মেসেজ ডিলিট হয়েছে।"
            } else {
                "২৪ ঘণ্টার পুরোনো কোনো OTP মেসেজ পাওয়া যায়নি।"
            }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    private fun isOtpThread(t: MessageThread): Boolean {
        if (!t.latestOtp.isNullOrBlank()) return true
        val low = t.lastMessage.lowercase()
        return low.contains("otp") ||
            low.contains("verification code") ||
            low.contains("verify") ||
            low.contains("pin code") ||
            low.contains("one-time")
    }

    private fun isPromoThread(t: MessageThread): Boolean {
        val addr = t.threadAddress.trim()
        val hasLetters = addr.any { it.isLetter() } && !addr.startsWith("sip:", ignoreCase = true)
        val shortCode = addr.count { it.isDigit() } in 3..6 && !addr.startsWith("+")
        val low = t.lastMessage.lowercase()
        val promoKeyword = low.contains("offer") ||
            low.contains("discount") ||
            low.contains("cashback") ||
            low.contains("% off") ||
            low.contains("gb ") ||
            low.contains("mb ") ||
            low.contains("tk") ||
            low.contains("recharge") ||
            low.contains("bonus") ||
            low.contains("অফার") ||
            low.contains("বোনাস")
        return hasLetters || shortCode || promoKeyword
    }

    fun observeThread(address: String): Flow<List<MessageItem>> =
        messagingRepository.observeThread(address)

    fun markThreadRead(address: String) {
        viewModelScope.launch { messagingRepository.markThreadRead(address) }
    }

    fun deleteThread(address: String) {
        viewModelScope.launch { messagingRepository.deleteThread(address) }
    }

    fun callParticipant(address: String) {
        if (address.isBlank()) return
        viewModelScope.launch {
            val settings = appPreferences.settingsFlow.first()
            val sipId = settings.defaultSipAccountId
                ?: uiState.value.sipAccounts.firstOrNull { it.enabled }?.id
            callRepository.placeSmartCall(
                number = address,
                contactName = null,
                selectedTransport = settings.defaultCallTransport,
                selectedSipAccountId = sipId
            )
        }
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
