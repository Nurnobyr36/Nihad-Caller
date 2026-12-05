package com.example.service.sip

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.NihadCallerApp
import com.example.R

class SipForegroundService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val status = intent?.getStringExtra(EXTRA_STATUS) ?: "SIP VoIP & Call Recorder Ready"
        val isInCall = intent?.getBooleanExtra(EXTRA_IS_IN_CALL, false) ?: false
        val notification = buildNotification(status)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val fgsType = if (isInCall) {
                    val hasMic = ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasMic) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    } else {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
                    }
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                }
                startForeground(NOTIFICATION_ID, notification, fgsType)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onFailure { primaryErr ->
            Log.w(TAG, "Primary startForeground failed (${primaryErr.message}), trying dataSync fallback")
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            }.onFailure { err ->
                Log.w(TAG, "Unable to enter foreground safely: ${err.message}")
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun buildNotification(status: String): Notification {
        val launchIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, NihadCallerApp.CHANNEL_SIP)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Nihad Caller VoIP")
            .setContentText(status)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(launchIntent)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "SipForegroundService"
        const val EXTRA_STATUS = "extra_sip_status"
        const val EXTRA_IS_IN_CALL = "extra_sip_is_in_call"
        const val NOTIFICATION_ID = 4102
    }
}
