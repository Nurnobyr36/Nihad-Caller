package com.example.service.telecom

import android.app.NotificationManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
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
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        orchestrator.onTelecomCallRemoved(call)
        val mgr = getSystemService(NotificationManager::class.java)
        mgr?.cancel(CALL_NOTIFICATION_ID)
    }

    @Deprecated("Deprecated in Java")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        @Suppress("DEPRECATION")
        super.onCallAudioStateChanged(audioState)
        orchestrator.onTelecomAudioStateChanged(audioState)
    }

    companion object {
        const val CALL_NOTIFICATION_ID = 3101
    }
}
