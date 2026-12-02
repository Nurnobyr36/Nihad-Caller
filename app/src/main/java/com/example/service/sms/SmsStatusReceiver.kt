package com.example.service.sms

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.dao.MessageDao
import com.example.domain.model.MessageDeliveryStatus
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class SmsStatusReceiver : BroadcastReceiver() {

    @Inject lateinit var messageDao: MessageDao

    override fun onReceive(context: Context, intent: Intent) {
        val messageId = intent.getLongExtra(EXTRA_MESSAGE_ID, -1L)
        if (messageId <= 0L) return

        val nextStatus = when (intent.action) {
            ACTION_SMS_SENT -> if (resultCode == Activity.RESULT_OK) {
                MessageDeliveryStatus.SENT
            } else {
                MessageDeliveryStatus.FAILED
            }
            ACTION_SMS_DELIVERED -> if (resultCode == Activity.RESULT_OK) {
                MessageDeliveryStatus.DELIVERED
            } else {
                MessageDeliveryStatus.SENT
            }
            else -> return
        }

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                messageDao.updateDeliveryStatus(messageId, nextStatus)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_SMS_SENT = "com.example.action.SMS_SENT"
        const val ACTION_SMS_DELIVERED = "com.example.action.SMS_DELIVERED"
        const val EXTRA_MESSAGE_ID = "extra_message_id"
    }
}
