package com.example.presentation.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.prefs.AppPreferences
import com.example.data.local.prefs.UserSettings
import com.example.data.remote.GoogleDriveBackupService
import com.example.data.repository.SipRepository
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppThemeMode
import com.example.domain.model.BackupProgressState
import com.example.domain.model.CallTransport
import com.example.domain.model.RecordingRule
import com.example.domain.model.RemoteUpdateManifest
import com.example.domain.model.RoutingRule
import com.example.domain.model.SipAccount
import com.example.domain.model.SipTransport
import com.example.domain.model.UpdateCheckState
import com.example.service.telecom.CallStateOrchestrator
import com.example.service.telecom.DualSimHelper
import com.example.service.updater.AppUpdaterManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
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
    private val updaterManager: AppUpdaterManager,
    private val dualSimHelper: DualSimHelper,
    private val callStateOrchestrator: CallStateOrchestrator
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

    fun setAppLanguage(language: AppLanguage) {
        viewModelScope.launch { appPreferences.setAppLanguage(language) }
    }

    fun setRecordingConfig(enabled: Boolean, rule: RecordingRule) {
        viewModelScope.launch { appPreferences.setAutoRecord(enabled, rule) }
    }

    fun setBiometricVault(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setBiometricVaultEnabled(enabled) }
    }

    fun setAutoBlockSpam(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setAutoBlockSpamEnabled(enabled) }
    }

    fun setBlockUnknownPrivateCalls(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setBlockUnknownPrivateCalls(enabled) }
    }

    fun setBlockedPrefixesCsv(csv: String) {
        viewModelScope.launch { appPreferences.setBlockedPrefixesCsv(csv) }
    }

    fun setDndConfig(enabled: Boolean, startHour: Int, endHour: Int) {
        viewModelScope.launch { appPreferences.setDndConfig(enabled, startHour, endHour) }
    }

    fun setFlipToSilenceEnabled(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setFlipToSilenceEnabled(enabled) }
    }

    fun setCallerNameAnnouncer(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setCallerNameAnnouncerEnabled(enabled) }
    }

    fun setFlashOnCall(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setFlashOnCallEnabled(enabled) }
    }

    fun setAutoReplyBusy(enabled: Boolean, message: String? = null) {
        viewModelScope.launch { appPreferences.setAutoReplyBusy(enabled, message) }
    }

    fun setAmarIpAutoPrefix880(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setAmarIpAutoPrefix880(enabled) }
    }

    fun triggerQuickFakeCall(
        callerName: String = "Office Boss",
        callerNumber: String = "+8801711000999",
        delaySeconds: Int = 5
    ) {
        callStateOrchestrator.scheduleFakeIncomingCall(callerName, callerNumber, delaySeconds)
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

    fun exportLocalBackup(uri: Uri) {
        viewModelScope.launch { driveBackupService.exportBackupToUri(uri) }
    }

    fun importLocalBackup(uri: Uri) {
        viewModelScope.launch { driveBackupService.importBackupFromUri(uri) }
    }

    init {
        viewModelScope.launch {
            kotlinx.coroutines.delay(3500L)
            val s = appPreferences.settingsFlow.first()
            if (s.autoCheckUpdatesOnLaunch && s.remoteUpdateUrl.startsWith("https://")) {
                updaterManager.checkRemoteJsonUpdate(s.remoteUpdateUrl, silentIfError = true)
            }
        }
    }

    fun updateRemoteManifestUrl(url: String) {
        viewModelScope.launch { appPreferences.setRemoteUpdateUrl(url) }
    }

    fun setGithubAutoUpdateRepo(repoSlug: String) {
        val clean = repoSlug.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .trim('/')
        viewModelScope.launch {
            appPreferences.setGithubRepoSlug(clean)
            if (clean.contains("/")) {
                val url = "https://raw.githubusercontent.com/$clean/main/version.json"
                updaterManager.checkRemoteJsonUpdate(url, silentIfError = false)
            }
        }
    }

    fun setAutoCheckUpdatesOnLaunch(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setAutoCheckUpdatesOnLaunch(enabled) }
    }

    fun checkRemoteUpdate(url: String) {
        viewModelScope.launch { updaterManager.checkRemoteJsonUpdate(url) }
    }

    fun downloadAndInstallRemoteUpdate(activity: Activity, manifest: RemoteUpdateManifest) {
        viewModelScope.launch { updaterManager.downloadAndInstallApk(activity, manifest) }
    }

    fun installPendingApk(activity: Activity) = updaterManager.installDownloadedApk(activity)

    fun openRemoteRelease(activity: Activity, manifest: RemoteUpdateManifest) =
        updaterManager.openExternalReleaseUrl(activity, manifest)

    fun dismissUpdateState() = updaterManager.resetState()
}
