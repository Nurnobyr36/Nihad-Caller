package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.example.service.sip.SipEngineManager
import com.example.service.telecom.DualSimHelper
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class NihadCallerApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var sipEngineManager: SipEngineManager
    @Inject lateinit var dualSimHelper: DualSimHelper

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        appScope.launch {
            dualSimHelper.registerSelfManagedSipPhoneAccount()
            dualSimHelper.refreshSimSlots()
            sipEngineManager.initializeAndRegisterAll(allowForegroundService = false)
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = getSystemService(NotificationManager::class.java) ?: return

        val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val callsChannel = NotificationChannel(
            CHANNEL_CALLS,
            getString(R.string.notification_channel_calls),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            setSound(
                ringtoneUri,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
        }

        val ongoingCallChannel = NotificationChannel(
            CHANNEL_ONGOING_CALL,
            "Ongoing Calls",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            setSound(null, null)
            enableVibration(false)
        }

        val sipChannel = NotificationChannel(
            CHANNEL_SIP,
            getString(R.string.notification_channel_sip),
            NotificationManager.IMPORTANCE_LOW
        )

        val msgChannel = NotificationChannel(
            CHANNEL_MESSAGES,
            getString(R.string.notification_channel_messages),
            NotificationManager.IMPORTANCE_HIGH
        )

        val backupChannel = NotificationChannel(
            CHANNEL_BACKUP,
            getString(R.string.notification_channel_backup),
            NotificationManager.IMPORTANCE_LOW
        )

        runCatching { mgr.deleteNotificationChannel(LEGACY_CHANNEL_MESSAGES) }
        mgr.createNotificationChannels(
            listOf(callsChannel, ongoingCallChannel, sipChannel, msgChannel, backupChannel)
        )
    }

    companion object {
        const val CHANNEL_CALLS = "nihad_calls"
        const val CHANNEL_ONGOING_CALL = "nihad_ongoing_call"
        const val CHANNEL_SIP = "nihad_sip"
        private const val LEGACY_CHANNEL_MESSAGES = "nihad_messages"
        const val CHANNEL_MESSAGES = "nihad_messages_v2"
        const val CHANNEL_BACKUP = "nihad_backup"
    }
}
