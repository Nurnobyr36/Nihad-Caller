package com.example.service.telecom

import android.Manifest
import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Telephony
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import com.example.domain.model.SimSlotInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DualSimHelper @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val telecomManager: TelecomManager? =
        context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager

    private val subscriptionManager: SubscriptionManager? =
        context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager

    private val _simSlots = MutableStateFlow<List<SimSlotInfo>>(emptyList())
    val simSlots: StateFlow<List<SimSlotInfo>> = _simSlots.asStateFlow()

    @Volatile
    private var slotIccIds: Map<Int, String> = emptyMap()

    fun registerSelfManagedSipPhoneAccount() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val tMgr = telecomManager ?: return
        runCatching {
            val handle = PhoneAccountHandle(
                ComponentName(context, SipConnectionService::class.java),
                SIP_PHONE_ACCOUNT_ID
            )
            val account = PhoneAccount.builder(handle, "Nihad SIP VoIP")
                .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)
                .addSupportedUriScheme(PhoneAccount.SCHEME_SIP)
                .addSupportedUriScheme(PhoneAccount.SCHEME_TEL)
                .build()
            tMgr.registerPhoneAccount(account)
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshSimSlots(): List<SimSlotInfo> {
        val hasPhonePerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        val subMgr = subscriptionManager
        if (!hasPhonePerm || subMgr == null) {
            val fallback = listOf(
                SimSlotInfo(0, -1, "SIM 1", "SIM 1", "", isActive = true),
                SimSlotInfo(1, -1, "SIM 2", "SIM 2", "", isActive = false)
            )
            _simSlots.value = fallback
            return fallback
        }

        val activeList: List<SubscriptionInfo> =
            runCatching { subMgr.activeSubscriptionInfoList ?: emptyList() }.getOrDefault(emptyList())

        slotIccIds = activeList.mapNotNull { info ->
            val icc = info.iccId?.takeIf { it.isNotBlank() }
            if (icc != null) info.simSlotIndex to icc else null
        }.toMap()

        val mapped = activeList.sortedBy { it.simSlotIndex }.map { info ->
            val carrier = info.carrierName?.toString()?.takeIf { it.isNotBlank() }
                ?: info.displayName?.toString()?.takeIf { it.isNotBlank() }
                ?: "SIM ${info.simSlotIndex + 1}"
            val number = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                runCatching { subMgr.getPhoneNumber(info.subscriptionId) }.getOrDefault("")
            } else {
                @Suppress("DEPRECATION")
                info.number ?: ""
            }
            SimSlotInfo(
                slotIndex = info.simSlotIndex,
                subscriptionId = info.subscriptionId,
                carrierName = carrier,
                displayName = "SIM ${info.simSlotIndex + 1} · $carrier",
                phoneNumber = number,
                isActive = true
            )
        }

        val finalSlots = if (mapped.isNotEmpty()) mapped else listOf(
            SimSlotInfo(0, -1, "SIM 1", "SIM 1 (Ready)", "", isActive = true)
        )
        _simSlots.value = finalSlots
        return finalSlots
    }

    fun isDefaultDialer(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            roleManager?.isRoleHeld(RoleManager.ROLE_DIALER) == true
        } else {
            telecomManager?.defaultDialerPackage == context.packageName
        }
    }

    fun isDefaultSmsApp(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            roleManager?.isRoleHeld(RoleManager.ROLE_SMS) == true
        } else {
            Telephony.Sms.getDefaultSmsPackage(context) == context.packageName
        }
    }

    fun createRoleRequestIntent(role: String): Intent? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java) ?: return null
            if (roleManager.isRoleAvailable(role) && !roleManager.isRoleHeld(role)) {
                return roleManager.createRequestRoleIntent(role)
            }
        } else if (role == RoleManager.ROLE_DIALER) {
            return Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).apply {
                putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, context.packageName)
            }
        } else if (role == RoleManager.ROLE_SMS) {
            return Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT).apply {
                putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, context.packageName)
            }
        }
        return null
    }

    @SuppressLint("MissingPermission")
    fun placeSimCall(number: String, simSlotIndex: Int): Boolean {
        val clean = number.trim()
        if (clean.isEmpty()) return false
        val uri = Uri.fromParts("tel", clean, null)
        val hasCallPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        val tMgr = telecomManager
        if (hasCallPerm && tMgr != null) {
            val accounts = runCatching { tMgr.callCapablePhoneAccounts }.getOrDefault(emptyList())
            val selectedHandle = resolveHandleForSlot(accounts, simSlotIndex)
            val extras = Bundle().apply {
                if (selectedHandle != null) {
                    putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, selectedHandle)
                }
            }
            return runCatching {
                tMgr.placeCall(uri, extras)
                true
            }.getOrElse {
                launchFallbackDialIntent(uri, hasCallPerm)
            }
        }
        return launchFallbackDialIntent(uri, hasCallPerm)
    }

    private fun launchFallbackDialIntent(uri: Uri, hasCallPerm: Boolean): Boolean {
        val action = if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun isSlotTwo(subscriptionId: Int): Boolean {
        if (subscriptionId < 0) return false
        val slots = _simSlots.value.ifEmpty { refreshSimSlots() }
        val matched = slots.firstOrNull { it.subscriptionId == subscriptionId }
        return matched?.slotIndex == 1
    }

    fun isSlotTwoAccountId(accountId: String?): Boolean {
        if (accountId.isNullOrBlank()) return false
        val slots = _simSlots.value.ifEmpty { refreshSimSlots() }
        val slot2SubId = slots.firstOrNull { it.slotIndex == 1 }?.subscriptionId
        val slot2Icc = slotIccIds[1]
        if (slot2Icc != null && (accountId.equals(slot2Icc, ignoreCase = true) || accountId.contains(slot2Icc, ignoreCase = true))) {
            return true
        }
        if (slot2SubId != null && slot2SubId > 0) {
            val subStr = slot2SubId.toString()
            if (accountId == subStr || matchesToken(accountId, subStr)) {
                return true
            }
        }
        return accountId == "1" || accountId.equals("sim2", ignoreCase = true)
    }

    @SuppressLint("MissingPermission")
    private fun resolveHandleForSlot(handles: List<PhoneAccountHandle>, slotIndex: Int): PhoneAccountHandle? {
        if (handles.isEmpty()) return null
        val slots = _simSlots.value
        val targetSubId = slots.firstOrNull { it.slotIndex == slotIndex }?.subscriptionId
        val targetIcc = slotIccIds[slotIndex]
        if (targetIcc != null) {
            handles.firstOrNull { it.id.equals(targetIcc, ignoreCase = true) || it.id.contains(targetIcc, ignoreCase = true) }
                ?.let { return it }
        }
        if (targetSubId != null && targetSubId > 0) {
            val subStr = targetSubId.toString()
            handles.firstOrNull { it.id == subStr || matchesToken(it.id, subStr) }?.let { return it }
        }
        return handles.getOrNull(slotIndex) ?: handles.firstOrNull()
    }

    private fun matchesToken(haystack: String, token: String): Boolean {
        val parts = haystack.split(Regex("[^0-9A-Za-z]+"))
        return parts.any { it == token }
    }

    companion object {
        private const val SIP_PHONE_ACCOUNT_ID = "nihad_sip_voip"
    }
}
