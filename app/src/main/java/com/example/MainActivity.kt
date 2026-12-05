package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.prefs.AppPreferences
import com.example.domain.model.AppThemeMode
import com.example.presentation.navigation.NihadCallerRoot
import com.example.service.sip.SipEngineManager
import com.example.service.telecom.DualSimHelper
import com.example.ui.theme.NihadCallerTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var appPreferences: AppPreferences
    @Inject lateinit var dualSimHelper: DualSimHelper
    @Inject lateinit var sipEngineManager: SipEngineManager

    private var pendingDialNumber by mutableStateOf<String?>(null)
    private var pendingSmsTarget by mutableStateOf<String?>(null)

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeIntent(intent)

        setContent {
            val settings by appPreferences.settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            val windowSize = calculateWindowSizeClass(this)

            NihadCallerTheme(themeMode = settings?.themeMode ?: AppThemeMode.DARK) {
                val bg = MaterialTheme.colorScheme.background
                val surf = MaterialTheme.colorScheme.surfaceContainerLow
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                colors = listOf(surf, bg, bg)
                            )
                        )
                ) {
                    NihadCallerRoot(
                        widthSizeClass = windowSize.widthSizeClass,
                        initialDialNumber = pendingDialNumber,
                        initialSmsTarget = pendingSmsTarget,
                        onConsumedDialNumber = { pendingDialNumber = null },
                        onConsumedSmsTarget = { pendingSmsTarget = null },
                        onRequestRoleIntent = { role -> dualSimHelper.createRoleRequestIntent(role) }
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        sipEngineManager.ensureForegroundServiceIfEnabled()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        extractDialNumber(intent)?.let { pendingDialNumber = it }
        extractSmsTarget(intent)?.let { pendingSmsTarget = it }
    }

    private fun extractDialNumber(intent: Intent?): String? {
        if (intent == null) return null
        val action = intent.action
        val data = intent.data
        return if ((action == Intent.ACTION_DIAL || action == Intent.ACTION_VIEW) && data?.scheme == "tel") {
            data.schemeSpecificPart
        } else null
    }

    private fun extractSmsTarget(intent: Intent?): String? {
        if (intent == null) return null
        val data = intent.data
        val scheme = data?.scheme
        return if (scheme == "sms" || scheme == "smsto" || scheme == "mms" || scheme == "mmsto") {
            data.schemeSpecificPart
        } else null
    }
}
