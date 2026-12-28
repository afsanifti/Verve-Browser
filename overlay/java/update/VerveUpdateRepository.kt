package org.chromium.chrome.browser.verve.update

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

class VerveUpdateRepository(
    private val context: Context,
    private val githubRepository: String = GITHUB_REPOSITORY,
) {
    companion object {
        const val GITHUB_REPOSITORY = "afsanifti/Verve-Browser"
    }

    private fun currentVersion(): Pair<Int, String> {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0L),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            info.versionCode
        }
        return code to (info.versionName ?: "0.0.0")
    }

    suspend fun fetchAvailableUpdate(): Result<AppUpdateManifest?> =
        fetchReleaseStatus().map { it.availableUpdate }

    suspend fun fetchReleaseStatus(): Result<ReleaseCheckResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (currentCode, currentName) = currentVersion()
                val manifestUrl =
                    "https://github.com/$githubRepository/releases/latest/download/update.json"
                val body = fetchTextOrNullOnNotFound(manifestUrl, currentName)
                    ?: return@runCatching ReleaseCheckResult(null, null, null)

                val json = JSONObject(body)
                val remoteCode = json.getInt("versionCode")
                val remoteName = json.getString("versionName").trim()
                val assetName = json.getString("apkAssetName").trim()
                val sha256 = json.getString("sha256").trim()
                val notes = json.optString("releaseNotes").trim()
                val sizeBytes = json.optLong("apkSizeBytes", 0L).coerceAtLeast(0L)

                check(remoteCode > 0 && remoteName.isNotEmpty() && sha256.length == 64) {
                    "Invalid update.json manifest fields"
                }

                val manifest = if (remoteCode > currentCode) {
                    val tag = if (remoteName.startsWith("v")) remoteName else "v$remoteName"
                    val downloadUrl = json.optString("apkDownloadUrl").trim().ifBlank {
                        "https://github.com/$githubRepository/releases/download/$tag/$assetName"
                    }
                    AppUpdateManifest(
                        versionCode = remoteCode,
                        versionName = remoteName,
                        apkAssetName = assetName,
                        sha256 = sha256,
                        releaseNotes = notes,
                        apkDownloadUrl = downloadUrl,
                        apkSizeBytes = sizeBytes,
                    )
                } else {
                    null
                }

                ReleaseCheckResult(
                    availableUpdate = manifest,
                    latestVersionName = remoteName,
                    latestReleaseNotes = notes.ifBlank { null },
                )
            }
        }

    suspend fun downloadAndVerifyApk(
        manifest: AppUpdateManifest,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            updatesDir.listFiles()?.forEach { file ->
                if (file.name != manifest.apkAssetName) file.delete()
            }

            val targetFile = File(updatesDir, manifest.apkAssetName)
            val tempFile = File(updatesDir, "${manifest.apkAssetName}.part")
            if (tempFile.exists()) tempFile.delete()

            val (_, currentName) = currentVersion()
            val conn = (URL(manifest.apkDownloadUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Accept", "application/octet-stream")
                setRequestProperty("User-Agent", "VerveBrowser/$currentName")
            }

            try {
                val code = conn.responseCode
                check(code in 200..299) { "APK download failed with HTTP $code" }

                val totalBytes = conn.contentLengthLong.takeIf { it > 0L } ?: manifest.apkSizeBytes
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L

                conn.inputStream.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buffer)
                            if (n == -1) break
                            output.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            downloaded += n
                            onProgress(downloaded, totalBytes)
                        }
                        output.flush()
                    }
                }

                val computed = digest.digest().joinToString("") { "%02x".format(it) }
                if (!computed.equals(manifest.sha256, ignoreCase = true)) {
                    tempFile.delete()
                    error("SHA-256 mismatch: expected ${manifest.sha256}, got $computed")
                }

                if (targetFile.exists()) targetFile.delete()
                check(tempFile.renameTo(targetFile)) { "Failed to finalize verified APK file" }
                targetFile
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun fetchTextOrNullOnNotFound(url: String, currentName: String): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 12_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "VerveBrowser/$currentName")
        }
        return try {
            val code = conn.responseCode
            if (code == 404) return null
            check(code in 200..299) { "Update check failed (HTTP $code)" }
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}