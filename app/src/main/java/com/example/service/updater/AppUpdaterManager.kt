package com.example.service.updater

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.BuildConfig
import com.example.data.remote.RemoteUpdateApi
import com.example.domain.model.RemoteUpdateManifest
import com.example.domain.model.UpdateCheckState
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppUpdaterManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val remoteUpdateApi: RemoteUpdateApi
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val _updateState = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val updateState: StateFlow<UpdateCheckState> = _updateState.asStateFlow()

    private var playUpdateManager: AppUpdateManager? = null
    private var cachedPlayInfo: AppUpdateInfo? = null

    private val playListener = InstallStateUpdatedListener { state ->
        when (state.installStatus()) {
            InstallStatus.DOWNLOADING -> {
                val total = state.totalBytesToDownload().coerceAtLeast(1L)
                val pct = ((state.bytesDownloaded() * 100L) / total).toInt().coerceIn(0, 100)
                _updateState.value = UpdateCheckState.Downloading(pct, "Google Play Update")
            }
            InstallStatus.DOWNLOADED -> {
                _updateState.value = UpdateCheckState.ReadyToInstall("Play Store Update", verifiedSha256 = true)
            }
            else -> Unit
        }
    }

    fun checkPlayStoreUpdate() {
        _updateState.value = UpdateCheckState.Checking
        val mgr = runCatching { AppUpdateManagerFactory.create(context) }.getOrNull()
        if (mgr == null) {
            _updateState.value = UpdateCheckState.Error("Google Play Services unavailable")
            return
        }
        playUpdateManager = mgr
        mgr.registerListener(playListener)
        mgr.appUpdateInfo
            .addOnSuccessListener { info ->
                cachedPlayInfo = info
                when {
                    info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE -> {
                        val flexibleAllowed = info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
                        _updateState.value = UpdateCheckState.PlayUpdateAvailable(
                            availableVersionCode = info.availableVersionCode(),
                            isFlexible = flexibleAllowed
                        )
                    }
                    info.installStatus() == InstallStatus.DOWNLOADED -> {
                        _updateState.value = UpdateCheckState.ReadyToInstall("Play Update", true)
                    }
                    else -> {
                        _updateState.value = UpdateCheckState.UpToDate
                    }
                }
            }
            .addOnFailureListener { err ->
                _updateState.value = UpdateCheckState.Error(
                    "Play update check unavailable on this build (${err.localizedMessage ?: "Not installed via Play"})"
                )
            }
    }

    fun startPlayUpdateFlow(activity: Activity, immediate: Boolean) {
        val mgr = playUpdateManager ?: return
        val info = cachedPlayInfo ?: return
        val type = if (immediate && info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) {
            AppUpdateType.IMMEDIATE
        } else {
            AppUpdateType.FLEXIBLE
        }
        runCatching {
            mgr.startUpdateFlowForResult(
                info,
                activity,
                AppUpdateOptions.newBuilder(type).build(),
                REQ_CODE_PLAY_UPDATE
            )
        }
    }

    fun completePlayUpdate() {
        playUpdateManager?.completeUpdate()
    }

    suspend fun checkRemoteJsonUpdate(manifestUrl: String) {
        if (!manifestUrl.startsWith("https://")) {
            _updateState.value = UpdateCheckState.Error("Enter a valid https:// version.json URL")
            return
        }
        _updateState.value = UpdateCheckState.Checking
        runCatching {
            val resp = remoteUpdateApi.fetchVersionJson(manifestUrl)
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code()} fetching version.json")
            }
            val body = resp.body()?.string() ?: throw IllegalStateException("Empty version.json")
            val manifest = json.decodeFromString<RemoteUpdateManifest>(body)
            if (manifest.versionCode > BuildConfig.VERSION_CODE) {
                _updateState.value = UpdateCheckState.RemoteUpdateAvailable(manifest)
            } else {
                _updateState.value = UpdateCheckState.UpToDate
            }
        }.onFailure { err ->
            _updateState.value = UpdateCheckState.Error(err.localizedMessage ?: "Failed to check remote manifest")
        }
    }

    fun openExternalReleaseUrl(activity: Activity, manifest: RemoteUpdateManifest) {
        val targetUrl = manifest.apkUrl.trim()
        if (!targetUrl.startsWith("https://")) {
            _updateState.value = UpdateCheckState.Error("Update URL must use https://")
            return
        }
        runCatching {
            val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(viewIntent)
            _updateState.value = UpdateCheckState.Idle
        }.onFailure { err ->
            _updateState.value = UpdateCheckState.Error(err.localizedMessage ?: "No browser available to open release link")
        }
    }

    fun resetState() {
        _updateState.value = UpdateCheckState.Idle
    }

    companion object {
        const val REQ_CODE_PLAY_UPDATE = 7201
    }
}
