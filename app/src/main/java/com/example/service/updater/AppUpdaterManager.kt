package com.example.service.updater

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.data.remote.RemoteUpdateApi
import com.example.domain.model.RemoteUpdateManifest
import com.example.domain.model.UpdateCheckState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppUpdaterManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val remoteUpdateApi: RemoteUpdateApi,
    private val okHttpClient: OkHttpClient
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val _updateState = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val updateState: StateFlow<UpdateCheckState> = _updateState.asStateFlow()

    @Volatile
    private var lastDownloadedApk: File? = null

    suspend fun checkRemoteJsonUpdate(manifestUrl: String, silentIfError: Boolean = false) {
        val cleanUrl = manifestUrl.trim()
        if (!cleanUrl.startsWith("https://") || cleanUrl.contains("updates.nihadcaller.example")) {
            if (!silentIfError) {
                _updateState.value = UpdateCheckState.Error("Configure your GitHub repo or https:// version.json URL first")
            }
            return
        }
        if (!silentIfError) {
            _updateState.value = UpdateCheckState.Checking
        }
        runCatching {
            val resp = remoteUpdateApi.fetchVersionJson(cleanUrl)
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code()} fetching version.json")
            }
            val body = resp.body()?.string() ?: throw IllegalStateException("Empty version.json")
            val parsed = json.decodeFromString<RemoteUpdateManifest>(body)
            val resolvedApkUrl = if (parsed.apkUrl.startsWith("https://")) {
                parsed.apkUrl
            } else {
                val baseDir = cleanUrl.substringBeforeLast("/")
                "$baseDir/${parsed.apkUrl.trimStart('/')}"
            }
            val manifest = parsed.copy(apkUrl = resolvedApkUrl)
            if (manifest.versionCode > BuildConfig.VERSION_CODE) {
                _updateState.value = UpdateCheckState.RemoteUpdateAvailable(manifest)
            } else if (!silentIfError) {
                _updateState.value = UpdateCheckState.UpToDate
            }
        }.onFailure { err ->
            if (!silentIfError) {
                _updateState.value = UpdateCheckState.Error(err.localizedMessage ?: "Failed to check remote manifest")
            }
        }
    }

    suspend fun downloadAndInstallApk(activity: Activity, manifest: RemoteUpdateManifest) {
        val targetUrl = manifest.apkUrl.trim()
        if (!targetUrl.startsWith("https://")) {
            _updateState.value = UpdateCheckState.Error("Update APK URL must use https://")
            return
        }

        val apkFile = withContext(Dispatchers.IO) {
            runCatching {
                _updateState.value = UpdateCheckState.Downloading(0, "v${manifest.versionName}")
                val downloadDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.apply { mkdirs() }
                    ?: File(context.cacheDir, "vault_exports").apply { mkdirs() }
                // Remove stale APK files cleanly
                downloadDir.listFiles()?.filter { it.name.endsWith(".apk") }?.forEach { it.delete() }

                val outFile = File(downloadDir, "NihadCaller-v${manifest.versionName}.apk")
                val request = Request.Builder().url(targetUrl).build()
                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("Download failed (HTTP ${response.code})")
                    }
                    val body = response.body ?: throw IllegalStateException("Empty APK response")
                    val totalBytes = body.contentLength()
                    val digest = MessageDigest.getInstance("SHA-256")
                    val buffer = ByteArray(16 * 1024)
                    var downloaded = 0L
                    var lastPct = -1

                    body.byteStream().use { input ->
                        outFile.outputStream().use { output ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                                downloaded += read
                                if (totalBytes > 0L) {
                                    val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                    if (pct != lastPct && (pct - lastPct >= 2 || pct == 100)) {
                                        lastPct = pct
                                        _updateState.value = UpdateCheckState.Downloading(pct, "v${manifest.versionName}")
                                    }
                                }
                            }
                            output.flush()
                        }
                    }

                    val expectedSha = manifest.sha256.trim().lowercase()
                    val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                    val hasValidChecksum = expectedSha.length == 64 && expectedSha.all { it in '0'..'9' || it in 'a'..'f' }
                    if (hasValidChecksum && actualSha != expectedSha) {
                        outFile.delete()
                        throw IllegalStateException("APK SHA-256 verification failed")
                    }

                    lastDownloadedApk = outFile
                    _updateState.value = UpdateCheckState.ReadyToInstall(
                        fileName = outFile.name,
                        verifiedSha256 = !hasValidChecksum || actualSha == expectedSha
                    )
                    outFile
                }
            }.onFailure { err ->
                _updateState.value = UpdateCheckState.Error(err.localizedMessage ?: "Failed to download APK")
            }.getOrNull()
        }

        if (apkFile != null && apkFile.exists()) {
            withContext(Dispatchers.Main) {
                installDownloadedApk(activity)
            }
        }
    }

    fun installDownloadedApk(activity: Activity) {
        val apkFile = lastDownloadedApk?.takeIf { it.exists() } ?: run {
            _updateState.value = UpdateCheckState.Error("Downloaded APK missing. Please download again.")
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !activity.packageManager.canRequestPackageInstalls()) {
            runCatching {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${activity.packageName}")
                )
                activity.startActivity(permIntent)
            }.onFailure {
                _updateState.value = UpdateCheckState.Error("Enable 'Install unknown apps' in Android Settings to install update.")
            }
            return
        }

        runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(installIntent)
        }.onFailure { err ->
            _updateState.value = UpdateCheckState.Error(err.localizedMessage ?: "Could not launch APK installer")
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
}
