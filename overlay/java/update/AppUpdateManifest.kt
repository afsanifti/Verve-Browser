package org.chromium.chrome.browser.verve.update

data class AppUpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val apkAssetName: String,
    val sha256: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
)

data class ReleaseCheckResult(
    val availableUpdate: AppUpdateManifest?,
    val latestVersionName: String?,
    val latestReleaseNotes: String?,
)