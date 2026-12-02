package com.example.service.telecom

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class CallActionReceiver : BroadcastReceiver() {

    @Inject lateinit var orchestrator: CallStateOrchestrator

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_ANSWER -> orchestrator.answerCall()
            ACTION_REJECT -> orchestrator.endOrRejectCall()
            ACTION_MUTE -> orchestrator.toggleMute()
        }
    }

    companion object {
        const val ACTION_ANSWER = "com.example.action.CALL_ANSWER"
        const val ACTION_REJECT = "com.example.action.CALL_REJECT"
        const val ACTION_MUTE = "com.example.action.CALL_MUTE"
    }
}
