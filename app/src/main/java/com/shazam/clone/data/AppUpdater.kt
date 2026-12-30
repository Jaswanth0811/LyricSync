package com.shazam.clone.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.shazam.clone.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val notes: String,
    val downloadUrl: String,
    val assetName: String,
    val assetSizeBytes: Long,
    val publishedAt: String,
    val htmlUrl: String,
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: AppReleaseInfo) : UpdateCheckResult
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

data class UpdateDownloadProgress(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

object AppUpdater {
    private const val GITHUB_OWNER = "Jaswanth0811"
    private const val GITHUB_REPO = "LyricSync"
    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    private const val RELEASES_LIST_URL =
        "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases?per_page=3"

    private val downloadClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    suspend fun checkForUpdates(
        currentVersion: String = BuildConfig.VERSION_NAME,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val headers = mapOf(
                "Accept" to "application/vnd.github+json",
                "User-Agent" to NetworkClient.USER_AGENT,
            )
            var resp = NetworkClient.getString(LATEST_RELEASE_URL, headers = headers)
            val releaseObj: JSONObject? = when {
                resp.success && resp.body.isNotBlank() -> runCatching { JSONObject(resp.body) }.getOrNull()
                resp.code == 404 -> {
                    resp = NetworkClient.getString(RELEASES_LIST_URL, headers = headers)
                    if (resp.success && resp.body.isNotBlank()) {
                        val arr = runCatching { JSONArray(resp.body) }.getOrNull()
                        var found: JSONObject? = null
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val cand = arr.optJSONObject(i) ?: continue
                                if (!cand.optBoolean("draft", false)) {
                                    found = cand
                                    break
                                }
                            }
                        }
                        found
                    } else null
                }
                else -> null
            }

            if (releaseObj == null) {
                return@withContext if (resp.code == 404) {
                    UpdateCheckResult.UpToDate(currentVersion)
                } else {
                    UpdateCheckResult.Error(
                        if (resp.code > 0) "Unable to check updates (HTTP ${resp.code})"
                        else "No internet connection"
                    )
                }
            }

            val tagName = releaseObj.optString("tag_name").trim()
            val cleanRemote = normalizeVersion(tagName)
            val cleanCurrent = normalizeVersion(currentVersion)
            if (cleanRemote.isBlank()) {
                return@withContext UpdateCheckResult.Error("Invalid release metadata")
            }

            val assets = releaseObj.optJSONArray("assets")
            var chosenAsset: JSONObject? = null
            if (assets != null) {
                // Strongly prefer LyricSync.apk, else any .apk asset
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val name = a.optString("name")
                    if (name.equals("LyricSync.apk", ignoreCase = true)) {
                        chosenAsset = a
                        break
                    }
                    if (chosenAsset == null && name.endsWith(".apk", ignoreCase = true)) {
                        chosenAsset = a
                    }
                }
            }

            val downloadUrl = chosenAsset?.optString("browser_download_url").orEmpty()
            val assetName = chosenAsset?.optString("name").orEmpty().ifBlank { "LyricSync.apk" }
            val assetSize = chosenAsset?.optLong("size", 0L) ?: 0L

            if (compareVersions(cleanRemote, cleanCurrent) > 0 && downloadUrl.startsWith("https://")) {
                val info = AppReleaseInfo(
                    tagName = tagName,
                    versionName = cleanRemote,
                    title = releaseObj.optString("name").trim().ifBlank { "LyricSync $tagName" },
                    notes = releaseObj.optString("body").trim(),
                    downloadUrl = downloadUrl,
                    assetName = assetName,
                    assetSizeBytes = assetSize,
                    publishedAt = releaseObj.optString("published_at").take(10),
                    htmlUrl = releaseObj.optString("html_url").trim(),
                )
                UpdateCheckResult.UpdateAvailable(info)
            } else {
                UpdateCheckResult.UpToDate(currentVersion)
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error(e.message ?: "Failed to check for updates")
        }
    }

    suspend fun downloadApk(
        context: Context,
        release: AppReleaseInfo,
        onProgress: (UpdateDownloadProgress) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean up any stale downloads first
        updatesDir.listFiles()?.forEach { f ->
            if (f.name != "LyricSync-update.apk.part") runCatching { f.delete() }
        }
        val partFile = File(updatesDir, "LyricSync-update.apk.part")
        val finalFile = File(updatesDir, "LyricSync-update.apk")
        if (partFile.exists()) runCatching { partFile.delete() }
        if (finalFile.exists()) runCatching { finalFile.delete() }

        val req = Request.Builder()
            .url(release.downloadUrl)
            .header("User-Agent", NetworkClient.USER_AGENT)
            .header("Accept", "application/octet-stream,application/vnd.android.package-archive,*/*")
            .build()

        val call = downloadClient.newCall(req)
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Download failed (HTTP ${resp.code})"))
                }
                val body = resp.body
                    ?: return@withContext Result.failure(IllegalStateException("Empty download response"))
                val totalBytes = when {
                    body.contentLength() > 0L -> body.contentLength()
                    release.assetSizeBytes > 0L -> release.assetSizeBytes
                    else -> -1L
                }

                var downloaded = 0L
                val startNs = System.nanoTime()
                var lastEmitNs = 0L
                val buffer = ByteArray(16 * 1024)

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read

                            val nowNs = System.nanoTime()
                            if (nowNs - lastEmitNs >= 75_000_000L || (totalBytes > 0L && downloaded >= totalBytes)) {
                                val elapsedSec = ((nowNs - startNs) / 1_000_000_000.0).coerceAtLeast(0.05)
                                val speed = (downloaded / elapsedSec).toLong()
                                onProgress(
                                    UpdateDownloadProgress(
                                        downloadedBytes = downloaded,
                                        totalBytes = totalBytes,
                                        speedBytesPerSec = speed,
                                    )
                                )
                                lastEmitNs = nowNs
                            }
                        }
                        output.flush()
                    }
                }

                if (downloaded < 512L * 1024L) {
                    runCatching { partFile.delete() }
                    return@withContext Result.failure(IllegalStateException("Downloaded file is incomplete"))
                }
                if (totalBytes > 0L && downloaded < totalBytes) {
                    runCatching { partFile.delete() }
                    return@withContext Result.failure(IllegalStateException("Download ended early"))
                }
                // Basic APK / ZIP signature sanity check (PK\x03\x04)
                val magic = ByteArray(4)
                val readMagic = FileInputStream(partFile).use { it.read(magic) }
                if (readMagic < 4 || magic[0] != 0x50.toByte() || magic[1] != 0x4B.toByte()) {
                    runCatching { partFile.delete() }
                    return@withContext Result.failure(IllegalStateException("Downloaded file is not a valid APK"))
                }

                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }

                val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.05)
                onProgress(
                    UpdateDownloadProgress(
                        downloadedBytes = downloaded,
                        totalBytes = downloaded,
                        speedBytesPerSec = (downloaded / elapsedSec).toLong(),
                    )
                )
                Result.success(finalFile)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            call.cancel()
            runCatching { partFile.delete() }
            throw e
        } catch (e: Exception) {
            call.cancel()
            runCatching { partFile.delete() }
            Result.failure(e)
        }
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        if (!apkFile.exists()) return false
        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile,
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "—"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) "%.1f MB".format(mb) else "${(bytes / 1024L).coerceAtLeast(1L)} KB"
    }

    private fun normalizeVersion(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V").trim()

    fun compareVersions(a: String, b: String): Int {
        val pa = normalizeVersion(a).substringBefore("-").split(".").map { it.toIntOrNull() ?: 0 }
        val pb = normalizeVersion(b).substringBefore("-").split(".").map { it.toIntOrNull() ?: 0 }
        val len = maxOf(pa.size, pb.size)
        for (i in 0 until len) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }
}
