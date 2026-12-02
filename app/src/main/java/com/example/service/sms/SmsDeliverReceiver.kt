package com.example.service.sms

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import androidx.core.app.NotificationCompat
import com.example.NihadCallerApp
import com.example.R
import com.example.data.local.dao.MessageDao
import com.example.data.local.entity.MessageEntity
import com.example.domain.model.MessageChannel
import com.example.domain.model.MessageDeliveryStatus
import com.example.service.sip.SipEngineManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class SmsDeliverReceiver : BroadcastReceiver() {

    @Inject lateinit var messageDao: MessageDao

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        val sender = messages.first().originatingAddress ?: "Unknown"
        val body = messages.joinToString("") { it.messageBody ?: "" }
        val subId = intent.getIntExtra("subscription", -1)
        val channel = if (subId % 2 == 1) MessageChannel.SMS_SIM_2 else MessageChannel.SMS_SIM_1
        val otp = SipEngineManager.extractOtp(body)

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                messageDao.insertMessage(
                    MessageEntity(
                        threadAddress = sender,
                        contactName = null,
                        body = body,
                        isOutgoing = false,
                        channel = channel,
                        timestampMillis = System.currentTimeMillis(),
                        deliveryStatus = MessageDeliveryStatus.RECEIVED,
                        isRead = false,
                        extractedOtp = otp
                    )
                )
                val notif = NotificationCompat.Builder(context, NihadCallerApp.CHANNEL_MESSAGES)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(sender)
                    .setContentText(body)
                    .setAutoCancel(true)
                    .build()
                context.getSystemService(NotificationManager::class.java)
                    ?.notify(sender.hashCode(), notif)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
