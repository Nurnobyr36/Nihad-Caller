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
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppThemeMode
import com.example.domain.model.CallTransport
import com.example.domain.model.RecordingRule
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "nihad_caller_prefs")

data class UserSettings(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val appLanguage: AppLanguage = AppLanguage.EN,
    val defaultCallTransport: CallTransport = CallTransport.SIM_1,
    val defaultSipAccountId: Long? = null,
    val askSimEveryCall: Boolean = false,
    val autoRecordEnabled: Boolean = false,
    val recordingRule: RecordingRule = RecordingRule.SIP_ONLY,
    val biometricVaultEnabled: Boolean = true,
    val lastBackupMillis: Long? = null,
    val remoteUpdateUrl: String = "https://updates.nihadcaller.example/version.json",
    val githubRepoSlug: String = "",
    val autoCheckUpdatesOnLaunch: Boolean = true,
    val activeDialSlotLabel: String = "SIM 1",
    val autoBlockSpamEnabled: Boolean = true,
    val blockUnknownPrivateCalls: Boolean = false,
    val blockedPrefixesCsv: String = "",
    val dndEnabled: Boolean = false,
    val dndStartHour: Int = 23,
    val dndEndHour: Int = 7,
    val flipToSilenceEnabled: Boolean = true,
    val callerNameAnnouncerEnabled: Boolean = true,
    val flashOnCallEnabled: Boolean = true,
    val autoReplyBusyEnabled: Boolean = true,
    val autoReplyMessage: String = "আমি এখন ব্যস্ত আছি, একটু পরে কল করছি। (Nihad Caller)",
    val amarIpAutoPrefix880: Boolean = false
)

@Singleton
class AppPreferences @Inject constructor(
    @ApplicationContext private val context: Context
) {
    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            themeMode = prefs[KEY_THEME_MODE]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                ?: AppThemeMode.DARK,
            appLanguage = prefs[KEY_APP_LANGUAGE]?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() }
                ?: AppLanguage.EN,
            defaultCallTransport = prefs[KEY_DEFAULT_TRANSPORT]?.let { runCatching { CallTransport.valueOf(it) }.getOrNull() }
                ?: CallTransport.SIM_1,
            defaultSipAccountId = prefs[KEY_DEFAULT_SIP_ID]?.takeIf { it > 0L },
            askSimEveryCall = prefs[KEY_ASK_SIM_EVERY_CALL] ?: false,
            autoRecordEnabled = prefs[KEY_AUTO_RECORD] ?: false,
            recordingRule = prefs[KEY_RECORDING_RULE]?.let { runCatching { RecordingRule.valueOf(it) }.getOrNull() }
                ?: RecordingRule.SIP_ONLY,
            biometricVaultEnabled = prefs[KEY_BIOMETRIC_VAULT] ?: true,
            lastBackupMillis = prefs[KEY_LAST_BACKUP_MILLIS]?.takeIf { it > 0L },
            remoteUpdateUrl = prefs[KEY_REMOTE_UPDATE_URL] ?: "https://updates.nihadcaller.example/version.json",
            githubRepoSlug = prefs[KEY_GITHUB_REPO_SLUG] ?: "",
            autoCheckUpdatesOnLaunch = prefs[KEY_AUTO_CHECK_UPDATES] ?: true,
            activeDialSlotLabel = prefs[KEY_ACTIVE_DIAL_LABEL] ?: "SIM 1",
            autoBlockSpamEnabled = prefs[KEY_AUTO_BLOCK_SPAM] ?: true,
            blockUnknownPrivateCalls = prefs[KEY_BLOCK_UNKNOWN_PRIVATE] ?: false,
            blockedPrefixesCsv = prefs[KEY_BLOCKED_PREFIXES_CSV] ?: "",
            dndEnabled = prefs[KEY_DND_ENABLED] ?: false,
            dndStartHour = prefs[KEY_DND_START_HOUR] ?: 23,
            dndEndHour = prefs[KEY_DND_END_HOUR] ?: 7,
            flipToSilenceEnabled = prefs[KEY_FLIP_TO_SILENCE] ?: true,
            callerNameAnnouncerEnabled = prefs[KEY_CALLER_ANNOUNCER] ?: true,
            flashOnCallEnabled = prefs[KEY_FLASH_ON_CALL] ?: true,
            autoReplyBusyEnabled = prefs[KEY_AUTO_REPLY_BUSY] ?: true,
            autoReplyMessage = prefs[KEY_AUTO_REPLY_MSG] ?: "আমি এখন ব্যস্ত আছি, একটু পরে কল করছি। (Nihad Caller)",
            amarIpAutoPrefix880 = prefs[KEY_AMARIP_PREFIX_880] ?: false
        )
    }

    suspend fun setAppLanguage(language: AppLanguage) {
        context.dataStore.edit { it[KEY_APP_LANGUAGE] = language.name }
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

    suspend fun setLastBackupMillis(millis: Long) {
        context.dataStore.edit { it[KEY_LAST_BACKUP_MILLIS] = millis }
    }

    suspend fun setRemoteUpdateUrl(url: String) {
        context.dataStore.edit { it[KEY_REMOTE_UPDATE_URL] = url.trim() }
    }

    suspend fun setGithubRepoSlug(slug: String, branch: String = "main") {
        val clean = slug.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .trim('/')
        val rawUrl = if (clean.contains("/")) {
            "https://raw.githubusercontent.com/$clean/$branch/version.json"
        } else ""
        context.dataStore.edit {
            it[KEY_GITHUB_REPO_SLUG] = clean
            if (rawUrl.isNotEmpty()) {
                it[KEY_REMOTE_UPDATE_URL] = rawUrl
            }
        }
    }

    suspend fun setAutoCheckUpdatesOnLaunch(enabled: Boolean) {
        context.dataStore.edit { it[KEY_AUTO_CHECK_UPDATES] = enabled }
    }

    suspend fun setAutoBlockSpamEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_AUTO_BLOCK_SPAM] = enabled }
    }

    suspend fun setCallerNameAnnouncerEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_CALLER_ANNOUNCER] = enabled }
    }

    suspend fun setFlashOnCallEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_FLASH_ON_CALL] = enabled }
    }

    suspend fun setAutoReplyBusy(enabled: Boolean, message: String? = null) {
        context.dataStore.edit {
            it[KEY_AUTO_REPLY_BUSY] = enabled
            if (message != null && message.isNotBlank()) {
                it[KEY_AUTO_REPLY_MSG] = message.trim()
            }
        }
    }

    suspend fun setAmarIpAutoPrefix880(enabled: Boolean) {
        context.dataStore.edit { it[KEY_AMARIP_PREFIX_880] = enabled }
    }

    suspend fun setBlockUnknownPrivateCalls(enabled: Boolean) {
        context.dataStore.edit { it[KEY_BLOCK_UNKNOWN_PRIVATE] = enabled }
    }

    suspend fun setBlockedPrefixesCsv(csv: String) {
        context.dataStore.edit { it[KEY_BLOCKED_PREFIXES_CSV] = csv.trim() }
    }

    suspend fun setDndConfig(enabled: Boolean, startHour: Int, endHour: Int) {
        context.dataStore.edit {
            it[KEY_DND_ENABLED] = enabled
            it[KEY_DND_START_HOUR] = startHour.coerceIn(0, 23)
            it[KEY_DND_END_HOUR] = endHour.coerceIn(0, 23)
        }
    }

    suspend fun setFlipToSilenceEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_FLIP_TO_SILENCE] = enabled }
    }

    companion object {
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_APP_LANGUAGE = stringPreferencesKey("app_language")
        private val KEY_DEFAULT_TRANSPORT = stringPreferencesKey("default_transport")
        private val KEY_DEFAULT_SIP_ID = longPreferencesKey("default_sip_id")
        private val KEY_ASK_SIM_EVERY_CALL = booleanPreferencesKey("ask_sim_every_call")
        private val KEY_AUTO_RECORD = booleanPreferencesKey("auto_record")
        private val KEY_RECORDING_RULE = stringPreferencesKey("recording_rule")
        private val KEY_BIOMETRIC_VAULT = booleanPreferencesKey("biometric_vault")
        private val KEY_LAST_BACKUP_MILLIS = longPreferencesKey("last_backup_millis")
        private val KEY_REMOTE_UPDATE_URL = stringPreferencesKey("remote_update_url")
        private val KEY_GITHUB_REPO_SLUG = stringPreferencesKey("github_repo_slug")
        private val KEY_AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates_on_launch")
        private val KEY_ACTIVE_DIAL_LABEL = stringPreferencesKey("active_dial_label")
        private val KEY_AUTO_BLOCK_SPAM = booleanPreferencesKey("auto_block_spam")
        private val KEY_BLOCK_UNKNOWN_PRIVATE = booleanPreferencesKey("block_unknown_private_calls")
        private val KEY_BLOCKED_PREFIXES_CSV = stringPreferencesKey("blocked_prefixes_csv")
        private val KEY_DND_ENABLED = booleanPreferencesKey("dnd_enabled")
        private val KEY_DND_START_HOUR = intPreferencesKey("dnd_start_hour")
        private val KEY_DND_END_HOUR = intPreferencesKey("dnd_end_hour")
        private val KEY_FLIP_TO_SILENCE = booleanPreferencesKey("flip_to_silence")
        private val KEY_CALLER_ANNOUNCER = booleanPreferencesKey("caller_name_announcer")
        private val KEY_FLASH_ON_CALL = booleanPreferencesKey("flash_on_call")
        private val KEY_AUTO_REPLY_BUSY = booleanPreferencesKey("auto_reply_busy")
        private val KEY_AUTO_REPLY_MSG = stringPreferencesKey("auto_reply_message")
        private val KEY_AMARIP_PREFIX_880 = booleanPreferencesKey("amarip_prefix_880")
    }
}
