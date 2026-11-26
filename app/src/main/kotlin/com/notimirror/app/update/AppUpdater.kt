package com.notimirror.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.notimirror.app.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

@Serializable
data class GitHubRelease(
    @SerialName("tag_name") val tagName: String = "",
    @SerialName("name") val name: String = "",
    @SerialName("body") val body: String = "",
    @SerialName("assets") val assets: List<GitHubAsset> = emptyList()
)

@Serializable
data class GitHubAsset(
    @SerialName("name") val name: String = "",
    @SerialName("browser_download_url") val downloadUrl: String = "",
    @SerialName("size") val size: Long = 0L
)

sealed class UpdateState {
    data object Idle : UpdateState()
    data object Checking : UpdateState()
    data object UpToDate : UpdateState()
    data class Available(
        val versionTag: String,
        val notes: String,
        val downloadUrl: String
    ) : UpdateState()
    data class Downloading(val progressPercent: Int) : UpdateState()
    data class ReadyToInstall(val apkFile: File) : UpdateState()
    data class Error(val message: String) : UpdateState()
}

class AppUpdater(private val context: Context) {

    companion object {
        private const val TAG = "AppUpdater"
        private const val PREFS_NAME = "notimirror_updater_prefs"
        private const val KEY_GITHUB_REPO = "key_github_repo"
        const val DEFAULT_REPO = "sanjayrams/Notimirror"

        fun isRemoteVersionNewer(remoteTag: String, currentVersionName: String, currentVersionCode: Int): Boolean {
            val cleanRemote = remoteTag.trim().removePrefix("v").removePrefix("V")
            val cleanCurrent = currentVersionName.trim().removePrefix("v").removePrefix("V")

            // Support build-N tags (e.g., build-12 -> compare against versionCode)
            if (cleanRemote.startsWith("build-", ignoreCase = true)) {
                val remoteBuild = cleanRemote.substringAfter("-").toIntOrNull() ?: return false
                return remoteBuild > currentVersionCode
            }

            val remoteParts = cleanRemote.split(".").map { it.takeWhile { ch -> ch.isDigit() }.toIntOrNull() ?: 0 }
            val currentParts = cleanCurrent.split(".").map { it.takeWhile { ch -> ch.isDigit() }.toIntOrNull() ?: 0 }
            val maxLen = maxOf(remoteParts.size, currentParts.size)

            for (i in 0 until maxLen) {
                val r = remoteParts.getOrElse(i) { 0 }
                val c = currentParts.getOrElse(i) { 0 }
                if (r > c) return true
                if (r < c) return false
            }
            return false
        }
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val _githubRepo = MutableStateFlow(prefs.getString(KEY_GITHUB_REPO, DEFAULT_REPO) ?: DEFAULT_REPO)
    val githubRepo: StateFlow<String> = _githubRepo.asStateFlow()

    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState: StateFlow<UpdateState> = _updateState.asStateFlow()

    fun setGithubRepo(repo: String) {
        val cleaned = repo.trim().removePrefix("https://github.com/").trim('/')
        _githubRepo.value = cleaned
        prefs.edit().putString(KEY_GITHUB_REPO, cleaned).apply()
    }

    fun checkForUpdates() {
        val repo = _githubRepo.value.trim()
        if (!repo.contains("/")) {
            _updateState.value = UpdateState.Error("Enter repo as owner/repo (e.g. sanjay/Notimirror)")
            return
        }

        _updateState.value = UpdateState.Checking
        scope.launch {
            try {
                val url = URL("https://api.github.com/repos/$repo/releases/latest")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "NotiMirror-Android")
                    connectTimeout = 10_000
                    readTimeout = 10_000
                }

                val code = conn.responseCode
                if (code == 404) {
                    _updateState.value = UpdateState.Error("No releases found at github.com/$repo")
                    return@launch
                }
                if (code !in 200..299) {
                    _updateState.value = UpdateState.Error("GitHub API error: HTTP $code")
                    return@launch
                }

                val bodyText = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val release = json.decodeFromString<GitHubRelease>(bodyText)
                val apkAsset = release.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }

                if (apkAsset == null) {
                    _updateState.value = UpdateState.Error("Latest release (${release.tagName}) has no APK attached")
                    return@launch
                }

                val newer = isRemoteVersionNewer(
                    remoteTag = release.tagName,
                    currentVersionName = BuildConfig.VERSION_NAME,
                    currentVersionCode = BuildConfig.VERSION_CODE
                )

                _updateState.value = if (newer) {
                    UpdateState.Available(
                        versionTag = release.tagName,
                        notes = release.body.ifBlank { "New build available on GitHub." },
                        downloadUrl = apkAsset.downloadUrl
                    )
                } else {
                    UpdateState.UpToDate
                }
            } catch (e: Exception) {
                Log.w(TAG, "Update check failed: ${e.message}")
                _updateState.value = UpdateState.Error("Check failed: ${e.localizedMessage ?: "Network error"}")
            }
        }
    }

    fun downloadAndInstall(downloadUrl: String) {
        _updateState.value = UpdateState.Downloading(0)
        scope.launch {
            try {
                val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
                val apkFile = File(updatesDir, "notimirror-update.apk")
                if (apkFile.exists()) apkFile.delete()

                var currentUrl = downloadUrl
                var conn: HttpURLConnection
                var redirects = 0
                while (true) {
                    conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        setRequestProperty("User-Agent", "NotiMirror-Android")
                        connectTimeout = 15_000
                        readTimeout = 30_000
                    }
                    val code = conn.responseCode
                    if (code in 300..399 && redirects < 5) {
                        val location = conn.getHeaderField("Location") ?: break
                        conn.disconnect()
                        currentUrl = location
                        redirects++
                    } else {
                        break
                    }
                }

                val totalBytes = conn.contentLengthLong.coerceAtLeast(1L)
                var downloaded = 0L

                conn.inputStream.use { input ->
                    FileOutputStream(apkFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val pct = ((downloaded * 100) / totalBytes).toInt().coerceIn(0, 100)
                            _updateState.value = UpdateState.Downloading(pct)
                        }
                    }
                }
                conn.disconnect()

                _updateState.value = UpdateState.ReadyToInstall(apkFile)
                launchInstaller(apkFile)
            } catch (e: Exception) {
                Log.e(TAG, "Download failed", e)
                _updateState.value = UpdateState.Error("Download failed: ${e.localizedMessage ?: "Unknown error"}")
            }
        }
    }

    fun launchInstaller(apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(permIntent)
            return
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )

        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
    }
}
