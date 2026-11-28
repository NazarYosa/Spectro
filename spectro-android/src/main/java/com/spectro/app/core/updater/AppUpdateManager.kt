package com.spectro.app.core.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.spectro.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class UpdateInfo(
    val version: String,
    val tagName: String,
    val releaseNotes: String,
    val apkUrl: String,
    val apkName: String,
    val apkSize: Long
)

sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState
    data class Progress(val percentage: Int, val downloadedBytes: Long, val totalBytes: Long) : UpdateDownloadState
    data class Success(val file: File) : UpdateDownloadState
    data class Failed(val error: String) : UpdateDownloadState
}

object AppUpdateManager {
    private const val GITHUB_LATEST_RELEASE_URL = "https://api.github.com/repos/NazarYosa/Spectro/releases/latest"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val _downloadState = MutableStateFlow<UpdateDownloadState>(UpdateDownloadState.Idle)
    val downloadState = _downloadState.asStateFlow()

    fun resetState() {
        _downloadState.value = UpdateDownloadState.Idle
    }

    suspend fun checkLatestUpdate(): Result<UpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(GITHUB_LATEST_RELEASE_URL)
                .header("Accept", "application/vnd.github.v3+json")
                .header("User-Agent", "Spectro-Android/${BuildConfig.VERSION_NAME}")
                .build()

            val response = httpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                return@runCatching null
            }

            val bodyString = response.body?.string() ?: return@runCatching null
            val json = JSONObject(bodyString)

            val tagName = json.optString("tag_name", "").trim()
            val rawVersion = tagName.removePrefix("v").trim()
            val notes = json.optString("body", "Pembaruan performa dan stabilitas Spectro.")

            val currentVersion = BuildConfig.VERSION_NAME
            if (!isNewer(rawVersion, currentVersion)) {
                return@runCatching null
            }

            val assetsArray = json.optJSONArray("assets") ?: return@runCatching null
            val apkAssets = mutableListOf<Triple<String, String, Long>>()

            for (i in 0 until assetsArray.length()) {
                val assetObj = assetsArray.getJSONObject(i)
                val name = assetObj.optString("name", "")
                val downloadUrl = assetObj.optString("browser_download_url", "")
                val size = assetObj.optLong("size", 0L)
                if (name.endsWith(".apk", ignoreCase = true) && downloadUrl.isNotBlank()) {
                    apkAssets.add(Triple(name, downloadUrl, size))
                }
            }

            if (apkAssets.isEmpty()) return@runCatching null

            val supportedAbis = Build.SUPPORTED_ABIS.map { it.lowercase() }
            val preferredAsset = if (supportedAbis.any { it.contains("arm64") }) {
                apkAssets.firstOrNull { it.first.contains("arm64-v8a", ignoreCase = true) }
                    ?: apkAssets.firstOrNull { it.first.contains("universal", ignoreCase = true) }
                    ?: apkAssets.first()
            } else {
                apkAssets.firstOrNull { it.first.contains("armeabi-v7a", ignoreCase = true) }
                    ?: apkAssets.firstOrNull { it.first.contains("universal", ignoreCase = true) }
                    ?: apkAssets.first()
            }

            UpdateInfo(
                version = rawVersion,
                tagName = tagName,
                releaseNotes = notes,
                apkUrl = preferredAsset.second,
                apkName = preferredAsset.first,
                apkSize = preferredAsset.third
            )
        }
    }

    suspend fun downloadAndInstall(context: Context, updateInfo: UpdateInfo): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            _downloadState.value = UpdateDownloadState.Progress(0, 0L, updateInfo.apkSize)

            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val targetFile = File(updatesDir, updateInfo.apkName)
            if (targetFile.exists()) {
                targetFile.delete()
            }

            val request = Request.Builder()
                .url(updateInfo.apkUrl)
                .header("User-Agent", "Spectro-Android/${BuildConfig.VERSION_NAME}")
                .build()

            val response = httpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                val err = "Gagal mengunduh APK: HTTP ${response.code}"
                _downloadState.value = UpdateDownloadState.Failed(err)
                throw IllegalStateException(err)
            }

            val body = response.body ?: throw IllegalStateException("Download body kosong")
            val totalBytes = if (body.contentLength() > 0) body.contentLength() else updateInfo.apkSize

            body.byteStream().use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buffer = ByteArray(8 * 1024)
                    var bytesRead: Int
                    var totalDownloaded = 0L

                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        output.write(buffer, 0, bytesRead)
                        totalDownloaded += bytesRead

                        val pct = if (totalBytes > 0) {
                            ((totalDownloaded * 100) / totalBytes).toInt().coerceIn(0, 100)
                        } else 50
                        _downloadState.value = UpdateDownloadState.Progress(pct, totalDownloaded, totalBytes)
                    }
                    output.flush()
                }
            }

            _downloadState.value = UpdateDownloadState.Success(targetFile)
            withContext(Dispatchers.Main) {
                installApk(context, targetFile)
            }
            targetFile
        }.onFailure {
            _downloadState.value = UpdateDownloadState.Failed(it.localizedMessage ?: "Terjadi kesalahan saat mengunduh")
        }
    }

    fun installApk(context: Context, file: File) {
        try {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun installLocalApk(context: Context, sourceUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val targetFile = File(updatesDir, "spectro-local-update.apk")
            if (targetFile.exists()) targetFile.delete()

            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output)
                    output.flush()
                }
            } ?: throw IllegalStateException("Tidak dapat membaca berkas APK lokal")

            withContext(Dispatchers.Main) {
                installApk(context, targetFile)
            }
        }
    }

    private fun isNewer(remote: String, local: String): Boolean {
        val rParts = remote.removePrefix("v").split(".").mapNotNull { it.toIntOrNull() }
        val lParts = local.removePrefix("v").split(".").mapNotNull { it.toIntOrNull() }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val l = lParts.getOrElse(i) { 0 }
            if (r > l) return true
            if (r < l) return false
        }
        return false
    }
}
