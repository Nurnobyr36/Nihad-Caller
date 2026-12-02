package com.example.service.telecom

import android.Manifest
import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Telephony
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

    @SuppressLint("MissingPermission")
    private fun resolveHandleForSlot(handles: List<PhoneAccountHandle>, slotIndex: Int): PhoneAccountHandle? {
        if (handles.isEmpty()) return null
        val slots = _simSlots.value
        val targetSubId = slots.firstOrNull { it.slotIndex == slotIndex }?.subscriptionId
        if (targetSubId != null && targetSubId > 0) {
            handles.firstOrNull { it.id.contains(targetSubId.toString()) }?.let { return it }
        }
        return handles.getOrNull(slotIndex) ?: handles.firstOrNull()
    }
}
