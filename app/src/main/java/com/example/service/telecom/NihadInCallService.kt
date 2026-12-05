package com.example.service.telecom

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.telecom.Call
import android.telecom.InCallService
import androidx.core.app.NotificationCompat
import com.example.NihadCallerApp
import com.example.R
import com.example.presentation.call.InCallActivity
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class NihadInCallService : InCallService() {

    @Inject lateinit var orchestrator: CallStateOrchestrator

    override fun onCreate() {
        super.onCreate()
        orchestrator.attachInCallService(this)
    }

    override fun onDestroy() {
        orchestrator.attachInCallService(null)
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        orchestrator.onTelecomCallAdded(call)
        val callState = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            call.details?.state
        } else {
            @Suppress("DEPRECATION")
            call.state
        }
        if (callState == Call.STATE_RINGING) {
            postIncomingCallNotification(call)
        }
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        orchestrator.onTelecomCallRemoved(call)
        val mgr = getSystemService(NotificationManager::class.java)
        mgr?.cancel(CALL_NOTIFICATION_ID)
    }

    private fun postIncomingCallNotification(call: Call) {
        val number = CallStateOrchestrator.extractTelecomNumber(call)
        val displayName = CallStateOrchestrator.extractTelecomDisplayName(call, number)
        val notifTitle = displayName ?: number
        val notifText = if (displayName != null) "$number · Incoming Call" else "Incoming Call"

        val fullScreenIntent = Intent(this, InCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NO_USER_ACTION or Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val fullScreenPending = PendingIntent.getActivity(
            this,
            101,
            fullScreenIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val answerPending = PendingIntent.getBroadcast(
            this,
            102,
            Intent(this, CallActionReceiver::class.java).apply { action = CallActionReceiver.ACTION_ANSWER },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val rejectPending = PendingIntent.getBroadcast(
            this,
            103,
            Intent(this, CallActionReceiver::class.java).apply { action = CallActionReceiver.ACTION_REJECT },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(this, NihadCallerApp.CHANNEL_CALLS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(notifTitle)
            .setContentText(notifText)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(Notification.CATEGORY_CALL)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setFullScreenIntent(fullScreenPending, true)
            .setContentIntent(fullScreenPending)
            .addAction(0, "Answer", answerPending)
            .addAction(0, "Decline", rejectPending)
            .build()

        val mgr = getSystemService(NotificationManager::class.java)
        mgr?.notify(CALL_NOTIFICATION_ID, notification)
    }

    companion object {
        const val CALL_NOTIFICATION_ID = 3101
    }
}
