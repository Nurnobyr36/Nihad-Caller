package com.example.service.sms

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.telephony.SmsManager

class RespondViaMessageService : Service() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val number = intent?.data?.schemeSpecificPart
        val body = intent?.getStringExtra(Intent.EXTRA_TEXT)
        if (!number.isNullOrBlank() && !body.isNullOrBlank()) {
            runCatching {
                val smsManager = getSystemService(SmsManager::class.java)
                smsManager?.sendTextMessage(number, null, body, null, null)
            }
        }
        stopSelf(startId)
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
