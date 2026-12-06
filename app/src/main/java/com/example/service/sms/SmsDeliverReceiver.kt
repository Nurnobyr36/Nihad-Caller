package com.example.service.sms

import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.example.data.local.dao.MessageDao
import com.example.data.local.entity.MessageEntity
import com.example.domain.model.MessageChannel
import com.example.domain.model.MessageDeliveryStatus
import com.example.service.sip.SipEngineManager
import com.example.service.telecom.DualSimHelper
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class SmsDeliverReceiver : BroadcastReceiver() {

    @Inject lateinit var messageDao: MessageDao
    @Inject lateinit var dualSimHelper: DualSimHelper

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        val sender = messages.first().originatingAddress ?: "Unknown"
        val body = messages.joinToString("") { it.messageBody ?: "" }
        val subId = intent.getIntExtra("subscription", -1)
        val channel = if (dualSimHelper.isSlotTwo(subId)) MessageChannel.SMS_SIM_2 else MessageChannel.SMS_SIM_1
        val otp = SipEngineManager.extractOtp(body)
        val now = System.currentTimeMillis()

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val resolvedName = MessageNotificationHelper.resolveContactName(context, sender)
                if (dualSimHelper.isDefaultSmsApp()) {
                    runCatching {
                        val values = ContentValues().apply {
                            put(Telephony.Sms.ADDRESS, sender)
                            put(Telephony.Sms.BODY, body)
                            put(Telephony.Sms.DATE, now)
                            put(Telephony.Sms.READ, 0)
                            put(Telephony.Sms.SEEN, 0)
                            if (subId > 0) {
                                put(Telephony.Sms.SUBSCRIPTION_ID, subId)
                            }
                        }
                        context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)
                    }
                }
                messageDao.insertMessage(
                    MessageEntity(
                        threadAddress = sender,
                        contactName = resolvedName,
                        body = body,
                        isOutgoing = false,
                        channel = channel,
                        timestampMillis = now,
                        deliveryStatus = MessageDeliveryStatus.RECEIVED,
                        isRead = false,
                        extractedOtp = otp
                    )
                )
                MessageNotificationHelper.showIncomingMessageNotification(
                    context = context,
                    sender = sender,
                    body = body,
                    channel = channel,
                    otp = otp,
                    preResolvedContactName = resolvedName
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}
