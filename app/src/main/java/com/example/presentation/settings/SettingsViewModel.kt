package com.example.presentation.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.example.data.local.prefs.AppPreferences
import com.example.data.local.prefs.UserSettings
import com.example.data.remote.GoogleDriveBackupService
import com.example.data.repository.SipRepository
import com.example.domain.model.AppThemeMode
import com.example.domain.model.BackupFrequency
import com.example.domain.model.BackupProgressState
import com.example.domain.model.CallTransport
import com.example.domain.model.RecordingRule
import com.example.domain.model.RemoteUpdateManifest
import com.example.domain.model.RoutingRule
import com.example.domain.model.SipAccount
import com.example.domain.model.SipTransport
import com.example.domain.model.UpdateCheckState
import com.example.service.backup.GoogleDriveBackupWorker
import com.example.service.telecom.DualSimHelper
import com.example.service.updater.AppUpdaterManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val settings: UserSettings = UserSettings(),
    val sipAccounts: List<SipAccount> = emptyList(),
    val routingRules: List<RoutingRule> = emptyList(),
    val backupState: BackupProgressState = BackupProgressState(),
    val updateState: UpdateCheckState = UpdateCheckState.Idle,
    val isDefaultDialer: Boolean = false,
    val isDefaultSms: Boolean = false
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val appPreferences: AppPreferences,
    private val sipRepository: SipRepository,
    private val driveBackupService: GoogleDriveBackupService,
    private val workManager: WorkManager,
    private val updaterManager: AppUpdaterManager,
    private val dualSimHelper: DualSimHelper
) : ViewModel() {

    private val _rolesTick = MutableStateFlow(0)

    val uiState: StateFlow<SettingsUiState> = combine(
        appPreferences.settingsFlow,
        sipRepository.accountsFlow,
        sipRepository.routingRulesFlow,
        driveBackupService.progressState,
        updaterManager.updateState,
        _rolesTick
    ) { arr ->
        val settings = arr[0] as UserSettings
        @Suppress("UNCHECKED_CAST")
        val sips = arr[1] as List<SipAccount>
        @Suppress("UNCHECKED_CAST")
        val rules = arr[2] as List<RoutingRule>
        val backup = arr[3] as BackupProgressState
        val update = arr[4] as UpdateCheckState
        SettingsUiState(
            settings = settings,
            sipAccounts = sips,
            routingRules = rules,
            backupState = backup,
            updateState = update,
            isDefaultDialer = dualSimHelper.isDefaultDialer(),
            isDefaultSms = dualSimHelper.isDefaultSmsApp()
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

    fun refreshRoles() {
        _rolesTick.value += 1
    }

    fun getRoleIntent(role: String): Intent? = dualSimHelper.createRoleRequestIntent(role)

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { appPreferences.setThemeMode(mode) }
    }

    fun setRecordingConfig(enabled: Boolean, rule: RecordingRule) {
        viewModelScope.launch { appPreferences.setAutoRecord(enabled, rule) }
    }

    fun setBiometricVault(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setBiometricVaultEnabled(enabled) }
    }

    fun saveSipAccount(
        id: Long,
        displayName: String,
        username: String,
        password: String,
        domain: String,
        port: Int,
        transport: SipTransport,
        enabled: Boolean,
        balanceApiUrl: String,
        lowBalanceThreshold: Double,
        setAsDefaultRoute: Boolean = false
    ) {
        viewModelScope.launch {
            val savedId = sipRepository.saveAccount(
                id, displayName, username, password, domain, port,
                transport, enabled, balanceApiUrl, lowBalanceThreshold
            )
            if (setAsDefaultRoute && enabled) {
                appPreferences.setDefaultCallRoute(CallTransport.SIP, savedId)
            }
        }
    }

    fun getSipPassword(id: Long): String = sipRepository.getPasswordForAccount(id)

    fun toggleSipAccount(account: SipAccount, enabled: Boolean) {
        viewModelScope.launch { sipRepository.toggleAccount(account, enabled) }
    }

    fun deleteSipAccount(id: Long) {
        viewModelScope.launch { sipRepository.deleteAccount(id) }
    }

    fun refreshAllBalances() {
        viewModelScope.launch { sipRepository.refreshAllBalances() }
    }

    fun saveRoutingRule(prefix: String, targetTransport: CallTransport, sipAccountId: Long?, label: String) {
        viewModelScope.launch {
            sipRepository.saveRoutingRule(
                RoutingRule(
                    prefix = prefix,
                    targetTransport = targetTransport,
                    targetSipAccountId = sipAccountId,
                    label = label,
                    enabled = true
                )
            )
        }
    }

    fun deleteRoutingRule(id: Long) {
        viewModelScope.launch { sipRepository.deleteRoutingRule(id) }
    }

    fun onGoogleSignedIn(email: String) {
        driveBackupService.updateSignedInAccount(email)
    }

    fun setBackupFrequency(frequency: BackupFrequency) {
        viewModelScope.launch {
            appPreferences.setBackupFrequency(frequency)
            GoogleDriveBackupWorker.schedulePeriodicBackup(workManager, frequency)
        }
    }

    fun triggerManualBackup(accessToken: String? = null) {
        GoogleDriveBackupWorker.enqueueManualBackup(workManager, isRestore = false, accessToken = accessToken)
    }

    fun triggerManualRestore(accessToken: String? = null) {
        GoogleDriveBackupWorker.enqueueManualBackup(workManager, isRestore = true, accessToken = accessToken)
    }

    fun updateRemoteManifestUrl(url: String) {
        viewModelScope.launch { appPreferences.setRemoteUpdateUrl(url) }
    }

    fun checkPlayUpdate() = updaterManager.checkPlayStoreUpdate()
    fun startPlayUpdate(activity: Activity, immediate: Boolean) = updaterManager.startPlayUpdateFlow(activity, immediate)
    fun completePlayUpdate() = updaterManager.completePlayUpdate()

    fun checkRemoteUpdate(url: String) {
        viewModelScope.launch { updaterManager.checkRemoteJsonUpdate(url) }
    }

    fun openRemoteRelease(activity: Activity, manifest: RemoteUpdateManifest) =
        updaterManager.openExternalReleaseUrl(activity, manifest)
    fun dismissUpdateState() = updaterManager.resetState()
}
