package com.example.service.sms

import android.app.Activity
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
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
        when (intent.action) {
            ACTION_COPY_OTP -> {
                val otp = intent.getStringExtra(EXTRA_OTP).orEmpty()
                val address = intent.getStringExtra(EXTRA_THREAD_ADDRESS).orEmpty()
                val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, 0)
                if (otp.isNotBlank()) {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("OTP", otp))
                    Toast.makeText(context, "OTP copied: $otp", Toast.LENGTH_SHORT).show()
                }
                if (notifId != 0) {
                    context.getSystemService(NotificationManager::class.java)?.cancel(notifId)
                }
                if (address.isNotBlank()) {
                    val pending = goAsync()
                    CoroutineScope(Dispatchers.IO).launch {
                        try {
                            messageDao.markThreadReadVariants(
                                com.example.data.repository.MessagingRepository.addressVariants(address)
                            )
                        } finally {
                            pending.finish()
                        }
                    }
                }
                return
            }
            ACTION_MARK_READ -> {
                val address = intent.getStringExtra(EXTRA_THREAD_ADDRESS).orEmpty()
                val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, 0)
                if (notifId != 0) {
                    context.getSystemService(NotificationManager::class.java)?.cancel(notifId)
                }
                if (address.isNotBlank()) {
                    val pending = goAsync()
                    CoroutineScope(Dispatchers.IO).launch {
                        try {
                            messageDao.markThreadReadVariants(
                                com.example.data.repository.MessagingRepository.addressVariants(address)
                            )
                        } finally {
                            pending.finish()
                        }
                    }
                }
                return
            }
        }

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
        const val ACTION_COPY_OTP = "com.example.action.COPY_OTP"
        const val ACTION_MARK_READ = "com.example.action.MARK_SMS_READ"
        const val EXTRA_MESSAGE_ID = "extra_message_id"
        const val EXTRA_OTP = "extra_otp"
        const val EXTRA_THREAD_ADDRESS = "extra_thread_address"
        const val EXTRA_NOTIF_ID = "extra_notif_id"
    }
}
