package com.example.service.sip

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class SipBootAndNetworkReceiver : BroadcastReceiver() {

    @Inject
    lateinit var sipEngineManager: SipEngineManager

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val pendingResult = goAsync()
            sipEngineManager.initializeAndRegisterAll(
                allowForegroundService = false,
                onComplete = { runCatching { pendingResult.finish() } }
            )
        }
    }
}
