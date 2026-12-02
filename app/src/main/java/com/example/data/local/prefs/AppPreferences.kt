package com.example.data.local.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AppThemeMode
import com.example.domain.model.BackupFrequency
import com.example.domain.model.CallTransport
import com.example.domain.model.RecordingRule
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "nihad_caller_prefs")

data class UserSettings(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val defaultCallTransport: CallTransport = CallTransport.SIM_1,
    val defaultSipAccountId: Long? = null,
    val askSimEveryCall: Boolean = false,
    val autoRecordEnabled: Boolean = false,
    val recordingRule: RecordingRule = RecordingRule.SIP_ONLY,
    val biometricVaultEnabled: Boolean = true,
    val backupFrequency: BackupFrequency = BackupFrequency.OFF,
    val lastBackupMillis: Long? = null,
    val remoteUpdateUrl: String = "https://updates.nihadcaller.example/version.json",
    val activeDialSlotLabel: String = "SIM 1"
)

@Singleton
class AppPreferences @Inject constructor(
    @ApplicationContext private val context: Context
) {
    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            themeMode = prefs[KEY_THEME_MODE]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                ?: AppThemeMode.SYSTEM,
            defaultCallTransport = prefs[KEY_DEFAULT_TRANSPORT]?.let { runCatching { CallTransport.valueOf(it) }.getOrNull() }
                ?: CallTransport.SIM_1,
            defaultSipAccountId = prefs[KEY_DEFAULT_SIP_ID]?.takeIf { it > 0L },
            askSimEveryCall = prefs[KEY_ASK_SIM_EVERY_CALL] ?: false,
            autoRecordEnabled = prefs[KEY_AUTO_RECORD] ?: false,
            recordingRule = prefs[KEY_RECORDING_RULE]?.let { runCatching { RecordingRule.valueOf(it) }.getOrNull() }
                ?: RecordingRule.SIP_ONLY,
            biometricVaultEnabled = prefs[KEY_BIOMETRIC_VAULT] ?: true,
            backupFrequency = prefs[KEY_BACKUP_FREQ]?.let { runCatching { BackupFrequency.valueOf(it) }.getOrNull() }
                ?: BackupFrequency.OFF,
            lastBackupMillis = prefs[KEY_LAST_BACKUP_MILLIS]?.takeIf { it > 0L },
            remoteUpdateUrl = prefs[KEY_REMOTE_UPDATE_URL] ?: "https://updates.nihadcaller.example/version.json",
            activeDialSlotLabel = prefs[KEY_ACTIVE_DIAL_LABEL] ?: "SIM 1"
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[KEY_THEME_MODE] = mode.name }
    }

    suspend fun setDefaultCallRoute(transport: CallTransport, sipAccountId: Long?) {
        context.dataStore.edit {
            it[KEY_DEFAULT_TRANSPORT] = transport.name
            it[KEY_DEFAULT_SIP_ID] = sipAccountId ?: -1L
        }
    }

    suspend fun setAskSimEveryCall(enabled: Boolean) {
        context.dataStore.edit { it[KEY_ASK_SIM_EVERY_CALL] = enabled }
    }

    suspend fun setAutoRecord(enabled: Boolean, rule: RecordingRule) {
        context.dataStore.edit {
            it[KEY_AUTO_RECORD] = enabled
            it[KEY_RECORDING_RULE] = rule.name
        }
    }

    suspend fun setBiometricVaultEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_BIOMETRIC_VAULT] = enabled }
    }

    suspend fun setBackupFrequency(frequency: BackupFrequency) {
        context.dataStore.edit { it[KEY_BACKUP_FREQ] = frequency.name }
    }

    suspend fun setLastBackupMillis(millis: Long) {
        context.dataStore.edit { it[KEY_LAST_BACKUP_MILLIS] = millis }
    }

    suspend fun setRemoteUpdateUrl(url: String) {
        context.dataStore.edit { it[KEY_REMOTE_UPDATE_URL] = url.trim() }
    }

    companion object {
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_DEFAULT_TRANSPORT = stringPreferencesKey("default_transport")
        private val KEY_DEFAULT_SIP_ID = longPreferencesKey("default_sip_id")
        private val KEY_ASK_SIM_EVERY_CALL = booleanPreferencesKey("ask_sim_every_call")
        private val KEY_AUTO_RECORD = booleanPreferencesKey("auto_record")
        private val KEY_RECORDING_RULE = stringPreferencesKey("recording_rule")
        private val KEY_BIOMETRIC_VAULT = booleanPreferencesKey("biometric_vault")
        private val KEY_BACKUP_FREQ = stringPreferencesKey("backup_frequency")
        private val KEY_LAST_BACKUP_MILLIS = longPreferencesKey("last_backup_millis")
        private val KEY_REMOTE_UPDATE_URL = stringPreferencesKey("remote_update_url")
        private val KEY_ACTIVE_DIAL_LABEL = stringPreferencesKey("active_dial_label")
        private val KEY_DEFAULT_SIM_SLOT = intPreferencesKey("default_sim_slot")
    }
}
