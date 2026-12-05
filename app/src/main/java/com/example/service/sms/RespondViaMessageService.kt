package com.example.service.sms

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.telephony.SmsManager
import com.example.data.local.dao.MessageDao
import com.example.data.local.entity.MessageEntity
import com.example.domain.model.MessageChannel
import com.example.domain.model.MessageDeliveryStatus
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class RespondViaMessageService : Service() {

    @Inject lateinit var messageDao: MessageDao
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val number = intent?.data?.schemeSpecificPart?.trim()
        val body = intent?.getStringExtra(Intent.EXTRA_TEXT)?.trim()
        if (!number.isNullOrBlank() && !body.isNullOrBlank()) {
            val sentOk = runCatching {
                val smsManager = getSystemService(SmsManager::class.java)
                val parts = smsManager?.divideMessage(body)
                if (parts != null && parts.size > 1) {
                    smsManager.sendMultipartTextMessage(number, null, parts, null, null)
                } else {
                    smsManager?.sendTextMessage(number, null, body, null, null)
                }
                true
            }.getOrDefault(false)

            scope.launch {
                runCatching {
                    messageDao.insertMessage(
                        MessageEntity(
                            threadAddress = number,
                            contactName = null,
                            body = body,
                            isOutgoing = true,
                            channel = MessageChannel.SMS_SIM_1,
                            timestampMillis = System.currentTimeMillis(),
                            deliveryStatus = if (sentOk) MessageDeliveryStatus.SENT else MessageDeliveryStatus.FAILED,
                            isRead = true
                        )
                    )
                }
            }
        }
        stopSelf(startId)
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
