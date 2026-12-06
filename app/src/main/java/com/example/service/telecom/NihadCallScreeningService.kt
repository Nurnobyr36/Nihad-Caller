package com.example.service.telecom

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import com.example.data.local.dao.BlockedNumberDao
import com.example.data.local.dao.CallLogDao
import com.example.data.local.entity.CallLogEntity
import com.example.data.local.prefs.AppPreferences
import com.example.data.repository.CallerIdRepository
import com.example.domain.model.CallDirection
import com.example.domain.model.CallTransport
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class NihadCallScreeningService : CallScreeningService() {

    @Inject lateinit var blockedNumberDao: BlockedNumberDao
    @Inject lateinit var appPreferences: AppPreferences
    @Inject lateinit var callerIdRepository: CallerIdRepository
    @Inject lateinit var callLogDao: CallLogDao

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onScreenCall(callDetails: Call.Details) {
        val isIncoming = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            callDetails.callDirection == Call.Details.DIRECTION_INCOMING
        } else {
            true
        }
        val rawNumber = callDetails.handle?.schemeSpecificPart.orEmpty().trim()
        if (!isIncoming) {
            respondToCall(callDetails, CallResponse.Builder().setDisallowCall(false).build())
            return
        }

        scope.launch {
            val settings = appPreferences.settingsFlow.first()
            val isPrivateOrUnknown = rawNumber.isBlank() ||
                callDetails.handlePresentation == android.telecom.TelecomManager.PRESENTATION_RESTRICTED ||
                callDetails.handlePresentation == android.telecom.TelecomManager.PRESENTATION_UNKNOWN
            val normalized = rawNumber.replace(Regex("[^+0-9]"), "")
            val normNoPlus = normalized.removePrefix("+")
            val blockedPrefixes = settings.blockedPrefixesCsv
                .split(",", ";", "\n")
                .map { it.trim().replace(Regex("[^+0-9]"), "") }
                .filter { it.length >= 2 }

            val prefixMatched = normalized.isNotEmpty() && blockedPrefixes.any { pref ->
                val cleanPref = pref.removePrefix("+")
                normalized.startsWith(pref) || normNoPlus.startsWith(cleanPref) ||
                    (normNoPlus.startsWith("88") && normNoPlus.drop(2).startsWith(cleanPref))
            }

            val profile = if (rawNumber.isNotBlank()) {
                callerIdRepository.lookupNumber(
                    rawNumber = rawNumber,
                    fallbackContactName = callDetails.callerDisplayName
                )
            } else null

            val explicitlyBlocked = normalized.isNotEmpty() &&
                blockedNumberDao.isBlockedAny(com.example.data.repository.MessagingRepository.addressVariants(rawNumber))
            val spamBlocked = settings.autoBlockSpamEnabled && profile?.isSpam == true && profile.spamScore >= 80
            val unknownBlocked = settings.blockUnknownPrivateCalls && isPrivateOrUnknown
            val shouldBlock = explicitlyBlocked || spamBlocked || prefixMatched || unknownBlocked

            if (shouldBlock) {
                respondToCall(
                    callDetails,
                    CallResponse.Builder()
                        .setDisallowCall(true)
                        .setRejectCall(true)
                        .setSkipCallLog(false)
                        .setSkipNotification(true)
                        .build()
                )
                runCatching {
                    val label = when {
                        unknownBlocked -> "Blocked Private/Unknown"
                        prefixMatched -> "Blocked Prefix"
                        else -> "Blocked Spam"
                    }
                    callLogDao.insertCallLog(
                        CallLogEntity(
                            number = rawNumber.ifBlank { "Private Number" },
                            contactName = callDetails.callerDisplayName?.trim()?.takeIf { it.isNotBlank() },
                            direction = CallDirection.BLOCKED,
                            transport = CallTransport.SIM_1,
                            simSlotIndex = 0,
                            carrierOrAccountLabel = label,
                            sipAccountId = null,
                            timestampMillis = System.currentTimeMillis(),
                            durationSeconds = 0L,
                            isSpam = true,
                            hasRecording = false
                        )
                    )
                }
            } else {
                val isDndNow = settings.dndEnabled && isWithinQuietHours(settings.dndStartHour, settings.dndEndHour)
                val allowStarredOrKnown = profile?.isFromContacts == true || profile?.isVerified == true
                val silenceCall = isDndNow && !allowStarredOrKnown
                val response = CallResponse.Builder()
                    .setDisallowCall(false)
                    .setSilenceCall(silenceCall)
                    .build()
                respondToCall(callDetails, response)
            }
        }
    }

    companion object {
        fun isWithinQuietHours(startHour: Int, endHour: Int): Boolean {
            val cal = java.util.Calendar.getInstance()
            val hour = cal.get(java.util.Calendar.HOUR_OF_DAY)
            return if (startHour == endHour) {
                true
            } else if (startHour < endHour) {
                hour in startHour until endHour
            } else {
                hour >= startHour || hour < endHour
            }
        }
    }
}
