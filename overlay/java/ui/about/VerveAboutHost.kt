package org.chromium.chrome.browser.verve.ui.about

import android.content.Context
import android.view.View
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import org.chromium.chrome.browser.verve.ui.R
import org.chromium.chrome.browser.night_mode.NightModeUtils
import org.chromium.chrome.browser.night_mode.ThemeType
import org.chromium.chrome.browser.verve.ui.theme.rememberWallpaperSeeds
import org.chromium.chrome.browser.verve.ui.theme.VerveThemePreferences
import org.chromium.chrome.browser.verve.ui.theme.rememberVerveColorScheme
import org.chromium.chrome.browser.verve.update.VerveAppUpdateController

object VerveAboutHost {
    @JvmStatic
    fun createAboutView(
        context: Context,
        lifecycleOwner: LifecycleOwner,
        chromiumVersion: String,
        osVersion: String,
        legalInfo: String,
        onLegalClick: Runnable?,
    ): View {
        return ComposeView(context).apply {
            setViewCompositionStrategy(
                ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed,
            )
            setContent {
                val themeStyle by VerveThemePreferences.styleFlow(context).collectAsState()
                val wallpaperSeeds = rememberWallpaperSeeds()
                val systemDark = isSystemInDarkTheme()
                val selectedTheme = remember(systemDark) { NightModeUtils.getThemeSetting() }
                val darkTheme = when (selectedTheme) {
                    ThemeType.LIGHT -> false
                    ThemeType.DARK -> true
                    else -> systemDark
                }
                val colorScheme = rememberVerveColorScheme(
                    seed = wallpaperSeeds?.primary,
                    style = themeStyle,
                    dark = darkTheme,
                    tertiarySeed = wallpaperSeeds?.secondary,
                )

                val scope = rememberCoroutineScope()
                val controller = remember(context.applicationContext, scope) {
                    VerveAppUpdateController(context.applicationContext, scope)
                }
                val bundledNotes = remember(context.applicationContext) {
                    runCatching {
                        context.resources.openRawResource(R.raw.release_notes)
                            .bufferedReader()
                            .use { it.readText() }
                    }.getOrDefault("")
                }

                DisposableEffect(lifecycleOwner, controller) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            controller.onAppResumed()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                MaterialTheme(colorScheme = colorScheme) {
                    AboutVerveScreen(
                        appVersion = controller.uiState.currentVersionName,
                        chromiumVersion = chromiumVersion,
                        osVersion = osVersion,
                        legalInfo = legalInfo,
                        bundledReleaseNotes = bundledNotes,
                        updateState = controller.uiState,
                        onLegalClick = onLegalClick?.let { cb -> { cb.run() } },
                        onCheckForUpdates = {
                            controller.checkForUpdates(
                                openSheetIfAvailable = false,
                                openSheetAlways = false,
                            )
                        },
                        onDownloadUpdate = {
                            controller.startDownload(autoLaunchInstaller = false)
                        },
                        onCancelDownload = { controller.cancelDownload() },
                        onInstallUpdate = { controller.installOrRequestPermission() },
                    )
                }
            }
        }
    }
}
