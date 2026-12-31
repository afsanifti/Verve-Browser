package org.chromium.chrome.browser.verve.update

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

enum class VerveUpdateStage {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    DOWNLOADING,
    VERIFYING,
    NEEDS_INSTALL_PERMISSION,
    READY_TO_INSTALL,
    ERROR,
}

data class VerveAppUpdateUiState(
    val stage: VerveUpdateStage = VerveUpdateStage.IDLE,
    val isSheetVisible: Boolean = false,
    val currentVersionName: String = "0.0.0",
    val availableUpdate: AppUpdateManifest? = null,
    val latestVersionName: String? = null,
    val latestReleaseNotes: String? = null,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val errorMessage: String? = null,
)

@Stable
class VerveAppUpdateController(
    context: Context,
    private val scope: CoroutineScope,
    private val repository: VerveUpdateRepository = VerveUpdateRepository(context.applicationContext),
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    var uiState by mutableStateOf(
        VerveAppUpdateUiState(currentVersionName = readVersionName(appContext)),
    )
        private set

    private var activeJob: Job? = null
    private var readyApkFile: File? = null
    private var lastAutoCheckElapsedMs: Long = -COOLDOWN_MS

    companion object {
        private const val COOLDOWN_MS = 30L * 60L * 1000L // 30 minutes
        private const val PROGRESS_INTERVAL_MS = 120L
    }

    private fun readVersionName(context: Context): String = runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0L),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        info.versionName ?: "0.0.0"
    }.getOrDefault("0.0.0")

    private fun updateState(transform: (VerveAppUpdateUiState) -> VerveAppUpdateUiState) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            uiState = transform(uiState)
        } else {
            mainHandler.post { uiState = transform(uiState) }
        }
    }

    fun checkForUpdatesOnAppOpen() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastAutoCheckElapsedMs < COOLDOWN_MS) return
        if (uiState.stage == VerveUpdateStage.DOWNLOADING ||
            uiState.stage == VerveUpdateStage.VERIFYING ||
            uiState.stage == VerveUpdateStage.CHECKING
        ) {
            return
        }
        checkForUpdates(openSheetIfAvailable = true, openSheetAlways = false)
    }

    fun openModalSheet() {
        updateState { it.copy(isSheetVisible = true) }
        if (uiState.stage == VerveUpdateStage.IDLE ||
            uiState.stage == VerveUpdateStage.UP_TO_DATE ||
            uiState.stage == VerveUpdateStage.ERROR
        ) {
            checkForUpdates(openSheetIfAvailable = true, openSheetAlways = true)
        }
    }

    fun dismissSheet() {
        updateState { it.copy(isSheetVisible = false) }
    }

    fun onAppResumed() {
        if (uiState.stage == VerveUpdateStage.NEEDS_INSTALL_PERMISSION &&
            readyApkFile?.exists() == true &&
            VerveApkInstaller.canInstallPackages(appContext)
        ) {
            updateState { it.copy(stage = VerveUpdateStage.READY_TO_INSTALL, errorMessage = null) }
        }
    }

    fun checkForUpdates(openSheetIfAvailable: Boolean = true, openSheetAlways: Boolean = false) {
        if (uiState.stage == VerveUpdateStage.DOWNLOADING ||
            uiState.stage == VerveUpdateStage.VERIFYING
        ) {
            if (openSheetAlways) updateState { it.copy(isSheetVisible = true) }
            return
        }

        lastAutoCheckElapsedMs = SystemClock.elapsedRealtime()
        activeJob?.cancel()
        updateState {
            it.copy(
                stage = VerveUpdateStage.CHECKING,
                isSheetVisible = it.isSheetVisible || openSheetAlways,
                errorMessage = null,
            )
        }

        activeJob = scope.launch {
            val result = repository.fetchReleaseStatus()
            result.fold(
                onSuccess = { status ->
                    val manifest = status.availableUpdate
                    if (manifest != null) {
                        VerveUpdateNotificationHelper.showUpdateAvailableNotification(
                            appContext,
                            manifest,
                        )
                        val cached = readyApkFile
                        val hasReadyFile = cached != null &&
                            cached.exists() &&
                            cached.name == manifest.apkAssetName
                        updateState {
                            it.copy(
                                stage = if (hasReadyFile) {
                                    VerveUpdateStage.READY_TO_INSTALL
                                } else {
                                    VerveUpdateStage.UPDATE_AVAILABLE
                                },
                                availableUpdate = manifest,
                                latestVersionName = status.latestVersionName ?: manifest.versionName,
                                latestReleaseNotes = status.latestReleaseNotes,
                                isSheetVisible = it.isSheetVisible || openSheetIfAvailable || openSheetAlways,
                                errorMessage = null,
                            )
                        }
                    } else {
                        readyApkFile = null
                        VerveUpdateNotificationHelper.cancelUpdateNotification(appContext)
                        updateState {
                            it.copy(
                                stage = VerveUpdateStage.UP_TO_DATE,
                                availableUpdate = null,
                                latestVersionName = status.latestVersionName ?: it.currentVersionName,
                                latestReleaseNotes = status.latestReleaseNotes,
                                isSheetVisible = openSheetAlways || it.isSheetVisible,
                                errorMessage = null,
                            )
                        }
                    }
                },
                onFailure = { err ->
                    if (err is CancellationException) return@fold
                    updateState {
                        it.copy(
                            stage = VerveUpdateStage.ERROR,
                            isSheetVisible = openSheetAlways || it.isSheetVisible,
                            errorMessage = err.message ?: "Could not check for updates.",
                        )
                    }
                },
            )
        }
    }

    fun startDownload(autoLaunchInstaller: Boolean = true) {
        val manifest = uiState.availableUpdate ?: return
        if (uiState.stage == VerveUpdateStage.DOWNLOADING ||
            uiState.stage == VerveUpdateStage.VERIFYING
        ) {
            return
        }

        activeJob?.cancel()
        var lastEmitMs = 0L
        var lastPercent = -1

        updateState {
            it.copy(
                stage = VerveUpdateStage.DOWNLOADING,
                isSheetVisible = true,
                downloadedBytes = 0L,
                totalBytes = manifest.apkSizeBytes,
                errorMessage = null,
            )
        }

        activeJob = scope.launch {
            val result = repository.downloadAndVerifyApk(manifest) { downloaded, total ->
                val now = SystemClock.elapsedRealtime()
                val percent = if (total > 0L) ((downloaded * 100L) / total).toInt() else -1
                val done = total > 0L && downloaded >= total
                if (done || percent != lastPercent || now - lastEmitMs >= PROGRESS_INTERVAL_MS) {
                    lastEmitMs = now
                    lastPercent = percent
                    updateState {
                        it.copy(
                            stage = if (done) {
                                VerveUpdateStage.VERIFYING
                            } else {
                                VerveUpdateStage.DOWNLOADING
                            },
                            downloadedBytes = downloaded,
                            totalBytes = if (total > 0L) total else it.totalBytes,
                        )
                    }
                }
            }

            result.fold(
                onSuccess = { apkFile ->
                    readyApkFile = apkFile
                    if (autoLaunchInstaller) {
                        launchInstaller(apkFile)
                    } else {
                        val needsPerm = !VerveApkInstaller.canInstallPackages(appContext)
                        updateState {
                            it.copy(
                                stage = if (needsPerm) {
                                    VerveUpdateStage.NEEDS_INSTALL_PERMISSION
                                } else {
                                    VerveUpdateStage.READY_TO_INSTALL
                                },
                                errorMessage = null,
                            )
                        }
                    }
                },
                onFailure = { err ->
                    if (err is CancellationException) return@fold
                    updateState {
                        it.copy(
                            stage = VerveUpdateStage.ERROR,
                            errorMessage = err.message ?: "Download or SHA-256 verification failed.",
                        )
                    }
                },
            )
        }
    }

    fun cancelDownload() {
        activeJob?.cancel()
        activeJob = null
        updateState {
            it.copy(
                stage = if (it.availableUpdate != null) {
                    VerveUpdateStage.UPDATE_AVAILABLE
                } else {
                    VerveUpdateStage.IDLE
                },
                downloadedBytes = 0L,
            )
        }
    }

    fun installOrRequestPermission() {
        val apkFile = readyApkFile
        if (apkFile == null || !apkFile.exists()) {
            startDownload()
            return
        }
        launchInstaller(apkFile)
    }

    private fun launchInstaller(apkFile: File) {
        if (!VerveApkInstaller.canInstallPackages(appContext)) {
            updateState {
                it.copy(
                    stage = VerveUpdateStage.NEEDS_INSTALL_PERMISSION,
                    isSheetVisible = true,
                    errorMessage = null,
                )
            }
            VerveApkInstaller.openUnknownSourcesSettings(appContext).onFailure { err ->
                updateState {
                    it.copy(
                        stage = VerveUpdateStage.ERROR,
                        errorMessage = err.message ?: "Could not open install permissions screen.",
                    )
                }
            }
            return
        }

        updateState {
            it.copy(
                stage = VerveUpdateStage.READY_TO_INSTALL,
                errorMessage = null,
            )
        }
        VerveApkInstaller.installApk(appContext, apkFile).onFailure { err ->
            updateState {
                it.copy(
                    stage = VerveUpdateStage.ERROR,
                    errorMessage = err.message ?: "Could not start the Android package installer.",
                )
            }
        }
    }
}
