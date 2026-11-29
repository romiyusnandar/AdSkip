package com.ryudev.adskip

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.edit
import androidx.core.net.toUri
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class UpdateManager(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    data class UpdateInfo(
        val newVersion: String,
        val downloadUrl: String,
        val fileName: String
    )

    data class CompletedDownload(
        val apkUri: Uri,
        val versionName: String
    )

    fun checkForUpdates(
        currentVersion: String,
        onUpdateAvailable: (UpdateInfo) -> Unit,
        onUpToDate: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        if (!isCheckingUpdates.compareAndSet(false, true)) return

        setUpdateStatus(context, STATUS_CHECKING)
        thread(name = "AdSkip-UpdateCheck") {
            try {
                val latestRelease = fetchLatestReleaseFromApi()
                    ?: fetchLatestReleaseFromWeb()

                if (latestRelease == null) {
                    setUpdateStatus(context, STATUS_ERROR)
                    onError("Failed to fetch latest release information")
                    return@thread
                }

                if (isNewerVersion(currentVersion, latestRelease.newVersion)) {
                    setUpdateStatus(context, STATUS_IDLE)
                    onUpdateAvailable(latestRelease)
                } else {
                    setUpdateStatus(context, STATUS_IDLE)
                    onUpToDate()
                }
            } catch (e: Exception) {
                setUpdateStatus(context, STATUS_ERROR)
                onError(e.message ?: "Failed to fetch update information")
            } finally {
                isCheckingUpdates.set(false)
            }
        }
    }

    private fun fetchLatestReleaseFromApi(): UpdateInfo? {
        return runCatching {
            val request = Request.Builder()
                .url(GITHUB_API_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", USER_AGENT)
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "GitHub API returned HTTP ${response.code}, falling back to web release check")
                    return null
                }

                val body = response.body.string()
                if (body.isBlank()) return null

                val json = JSONObject(body)
                val latestVersion = json.optString("tag_name", "")
                    .trim()
                    .removePrefix("v")
                    .removePrefix("V")
                if (latestVersion.isEmpty()) return null

                val apkAsset = findApkAsset(json) ?: return null
                UpdateInfo(
                    newVersion = latestVersion,
                    downloadUrl = apkAsset.first,
                    fileName = apkAsset.second
                )
            }
        }.onFailure { e ->
            Log.w(TAG, "GitHub API check failed: ${e.message}")
        }.getOrNull()
    }

    /**
     * Fallback that resolves the latest release tag via GitHub web redirect and expanded assets HTML.
     * Avoids the 60 req/hour unauthenticated rate limit on api.github.com.
     */
    private fun fetchLatestReleaseFromWeb(): UpdateInfo? {
        return runCatching {
            val redirectRequest = Request.Builder()
                .url(GITHUB_WEB_LATEST_URL)
                .head()
                .header("User-Agent", USER_AGENT)
                .build()

            val tagName = httpClient.newCall(redirectRequest).execute().use { response ->
                if (!response.isSuccessful) return null
                extractTagFromReleaseUrl(response.request.url.toString())
            } ?: return null

            val latestVersion = tagName.trim().removePrefix("v").removePrefix("V")
            if (latestVersion.isEmpty()) return null

            val assetsRequest = Request.Builder()
                .url("$GITHUB_WEB_EXPANDED_ASSETS_BASE/$tagName")
                .header("User-Agent", USER_AGENT)
                .build()

            val apkAsset = httpClient.newCall(assetsRequest).execute().use { response ->
                if (!response.isSuccessful) null
                else extractApkAssetFromExpandedHtml(response.body.string())
            } ?: ("$GITHUB_WEB_DOWNLOAD_BASE/$tagName/app-release.apk" to "app-release.apk")

            UpdateInfo(
                newVersion = latestVersion,
                downloadUrl = apkAsset.first,
                fileName = apkAsset.second
            )
        }.onFailure { e ->
            Log.w(TAG, "GitHub web fallback check failed: ${e.message}")
        }.getOrNull()
    }

    fun downloadUpdate(updateInfo: UpdateInfo): Long {
        val request = DownloadManager.Request(updateInfo.downloadUrl.toUri())
            .setTitle("Downloading AdSkip ${updateInfo.newVersion}")
            .setDescription("Preparing update package")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(
                context,
                Environment.DIRECTORY_DOWNLOADS,
                updateInfo.fileName
            )
            .setMimeType("application/vnd.android.package-archive")
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(true)

        val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val downloadId = downloadManager.enqueue(request)
        setUpdateStatus(context, STATUS_DOWNLOADING)
        prefs.edit {
            putLong(KEY_PENDING_DOWNLOAD_ID, downloadId)
            putString(KEY_PENDING_VERSION_NAME, updateInfo.newVersion)
            remove(KEY_PENDING_APK_URI)
        }
        return downloadId
    }

    fun consumeCompletedDownload(downloadId: Long): CompletedDownload? {
        val expectedId = prefs.getLong(KEY_PENDING_DOWNLOAD_ID, -1L)
        if (downloadId <= 0L || expectedId != downloadId) return null

        val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val query = DownloadManager.Query().setFilterById(downloadId)
        downloadManager.query(query)?.use { cursor ->
            if (!cursor.moveToFirst()) return null

            val statusColumn = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
            if (statusColumn == -1) return null
            val status = cursor.getInt(statusColumn)
            if (status != DownloadManager.STATUS_SUCCESSFUL) {
                clearPendingDownload()
                setUpdateStatus(context, STATUS_ERROR)
                return null
            }

            val uri = downloadManager.getUriForDownloadedFile(downloadId) ?: run {
                val localUriColumn = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
                if (localUriColumn == -1) return null
                val localUri = cursor.getString(localUriColumn) ?: return null
                localUri.toUri()
            }

            val versionName = prefs.getString(KEY_PENDING_VERSION_NAME, "0") ?: "0"
            clearPendingDownload()
            return CompletedDownload(apkUri = uri, versionName = versionName)
        }
        return null
    }

    fun canInstallPackages(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()
    }

    fun installApk(apkUri: Uri) {
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(installIntent)
        }.onFailure { e ->
            Log.e(TAG, "Failed to launch APK installer: ${e.message}", e)
            setUpdateStatus(context, STATUS_ERROR)
        }
    }

    fun openUnknownSourcesSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            "package:${context.packageName}".toUri()
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(intent)
        }.onFailure { e ->
            Log.e(TAG, "Failed to open unknown sources settings: ${e.message}", e)
        }
    }

    fun savePendingInstallUri(apkUri: Uri) {
        prefs.edit { putString(KEY_PENDING_APK_URI, apkUri.toString()) }
    }

    fun consumePendingInstallUri(): Uri? {
        val pending = prefs.getString(KEY_PENDING_APK_URI, null) ?: return null
        prefs.edit { remove(KEY_PENDING_APK_URI) }
        return pending.toUri()
    }

    private fun clearPendingDownload() {
        prefs.edit {
            remove(KEY_PENDING_DOWNLOAD_ID)
            remove(KEY_PENDING_VERSION_NAME)
        }
    }

    private fun findApkAsset(json: JSONObject): Pair<String, String>? {
        val assets = json.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "")
            if (!name.lowercase(Locale.US).endsWith(".apk")) continue
            val url = asset.optString("browser_download_url", "")
            if (url.isBlank()) continue
            return url to name
        }
        return null
    }

    companion object {
        private const val TAG = "UpdateManager"
        private const val USER_AGENT = "AdSkip-Android"
        private const val GITHUB_REPO = "romiyusnandar/AdSkip"
        private const val GITHUB_API_URL = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
        private const val GITHUB_WEB_LATEST_URL = "https://github.com/$GITHUB_REPO/releases/latest"
        private const val GITHUB_WEB_EXPANDED_ASSETS_BASE = "https://github.com/$GITHUB_REPO/releases/expanded_assets"
        private const val GITHUB_WEB_DOWNLOAD_BASE = "https://github.com/$GITHUB_REPO/releases/download"
        private val APK_HREF_REGEX = Regex("""href="([^"]+\.apk)"""", RegexOption.IGNORE_CASE)

        private const val PREFS_NAME = "update_prefs"
        private const val KEY_PENDING_DOWNLOAD_ID = "pending_download_id"
        private const val KEY_PENDING_VERSION_NAME = "pending_version_name"
        private const val KEY_PENDING_APK_URI = "pending_apk_uri"
        private const val KEY_AUTO_UPDATE_ENABLED = "auto_update_enabled"
        private const val KEY_UPDATE_STATUS = "update_status"

        const val STATUS_DISABLED = "disabled"
        const val STATUS_IDLE = "idle"
        const val STATUS_CHECKING = "checking"
        const val STATUS_DOWNLOADING = "downloading"
        const val STATUS_READY = "ready"
        const val STATUS_WAITING_PERMISSION = "waiting_permission"
        const val STATUS_ERROR = "error"

        private val isCheckingUpdates = AtomicBoolean(false)

        private val httpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()
        }

        val updateStatusState = mutableStateOf(STATUS_IDLE)

        internal fun extractTagFromReleaseUrl(url: String): String? {
            val marker = "/releases/tag/"
            val idx = url.indexOf(marker)
            if (idx == -1) return null
            val rawTag = url.substring(idx + marker.length)
                .substringBefore('?')
                .substringBefore('#')
                .trimEnd('/')
            return rawTag.takeIf { it.isNotEmpty() }
        }

        internal fun extractApkAssetFromExpandedHtml(html: String): Pair<String, String>? {
            val match = APK_HREF_REGEX.find(html) ?: return null
            val rawHref = match.groupValues[1].trim()
            if (rawHref.isEmpty()) return null
            val fullUrl = if (rawHref.startsWith("http://") || rawHref.startsWith("https://")) {
                rawHref
            } else {
                "https://github.com$rawHref"
            }
            val fileName = fullUrl.substringAfterLast('/').substringBefore('?')
            if (fileName.isBlank()) return null
            return fullUrl to fileName
        }

        internal fun isNewerVersion(current: String, latest: String): Boolean {
            val currentParts = parseVersionParts(current)
            val latestParts = parseVersionParts(latest)
            if (currentParts.isEmpty() || latestParts.isEmpty()) {
                return false
            }

            val size = maxOf(currentParts.size, latestParts.size)
            for (i in 0 until size) {
                val currentPart = currentParts.getOrElse(i) { 0 }
                val latestPart = latestParts.getOrElse(i) { 0 }
                if (latestPart > currentPart) return true
                if (latestPart < currentPart) return false
            }
            return false
        }

        private fun parseVersionParts(version: String): List<Int> {
            val clean = version.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .substringBefore('+')
            if (clean.isEmpty()) return emptyList()
            return clean.split('.').mapNotNull { it.toIntOrNull() }
        }

        fun syncState(context: Context) {
            updateStatusState.value = getUpdateStatus(context)
        }

        fun isAutoUpdateEnabled(context: Context): Boolean {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_AUTO_UPDATE_ENABLED, false)
        }

        fun setAutoUpdateEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                putBoolean(KEY_AUTO_UPDATE_ENABLED, enabled)
            }

            setUpdateStatus(
                context,
                if (enabled) STATUS_IDLE else STATUS_DISABLED
            )
        }

        fun getUpdateStatus(context: Context): String {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_UPDATE_STATUS, STATUS_IDLE)
                ?: STATUS_IDLE
        }

        fun setUpdateStatus(context: Context, status: String) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                putString(KEY_UPDATE_STATUS, status)
            }
            updateStatusState.value = status
        }
    }
}
