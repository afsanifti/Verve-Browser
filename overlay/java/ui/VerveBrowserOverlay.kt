package org.chromium.chrome.browser.verve.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import org.chromium.chrome.browser.verve.update.VerveAppUpdateController
import org.chromium.chrome.browser.verve.update.VerveAppUpdateSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsControllerCompat
import org.chromium.chrome.browser.verve.ui.searchpill.ExpressiveBottomToolbar
import com.materialkolor.dynamiccolor.ColorSpec
import org.chromium.chrome.browser.verve.ui.theme.AppThemeStyle
import org.chromium.chrome.browser.verve.ui.theme.VerveThemePreferences
import org.chromium.chrome.browser.verve.ui.theme.rememberAnimatedColorScheme
import org.chromium.chrome.browser.verve.ui.theme.rememberChromeIsDarkTheme
import org.chromium.chrome.browser.verve.ui.theme.rememberVerveColorScheme
import org.chromium.chrome.browser.verve.ui.theme.rememberWallpaperSeeds

@Composable
fun VerveBrowserOverlay(
    state: VerveUiState,
    actions: VerveBrowserActions
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val themeStyle by VerveThemePreferences.styleFlow(context).collectAsState()
    val wallpaperSeeds = rememberWallpaperSeeds()
    val darkTheme = rememberChromeIsDarkTheme()
    val colorScheme = rememberVerveColorScheme(
        seed = wallpaperSeeds?.primary,
        style = themeStyle,
        dark = darkTheme,
        tertiarySeed = wallpaperSeeds?.secondary,
        isIncognito = state.isIncognito,
    )

    var inputText by remember { mutableStateOf("") }
    var isCollapsed by remember { mutableStateOf(false) }
    var isSearchFocused by remember { mutableStateOf(false) }
    var isThemeLoading by remember { mutableStateOf(false) }
    var hasInitializedTheme by remember { mutableStateOf(false) }

    LaunchedEffect(themeStyle) {
        if (!hasInitializedTheme) {
            hasInitializedTheme = true
        } else {
            isThemeLoading = true
        }
    }

    LaunchedEffect(view) {
        val activity = view.context.findActivity() ?: return@LaunchedEffect
        VerveOverlayHost.configureEdgeToEdgeWindow(activity)
    }

    val isToolbarVisible =
        !state.isFullscreen &&
            !state.isTabSwitcherOpen &&
            !state.isWebTextInputFocused

    LaunchedEffect(state.currentUrl) {
        if (!isSearchFocused) {
            inputText = if (state.isWebMode) state.currentUrl else ""
            isCollapsed = false
        }
    }

    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(isSearchFocused) {
        if (isSearchFocused) {
            keyboardController?.show()
        }
    }

    LaunchedEffect(isToolbarVisible) {
        if (!isToolbarVisible && isSearchFocused) {
            isSearchFocused = false
        }
    }

    MaterialTheme(colorScheme = colorScheme) {
        val updateScope = rememberCoroutineScope()
        val updateController = remember(context) {
            VerveAppUpdateController(context, updateScope)
        }
        val lifecycleOwner = remember(view) {
            view.context.findActivity() as? LifecycleOwner
        }

        DisposableEffect(lifecycleOwner, updateController) {
            val owner = lifecycleOwner ?: return@DisposableEffect onDispose {}
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> updateController.checkForUpdatesOnAppOpen()
                    Lifecycle.Event.ON_RESUME -> updateController.onAppResumed()
                    else -> Unit
                }
            }
            owner.lifecycle.addObserver(observer)
            onDispose { owner.lifecycle.removeObserver(observer) }
        }

        LaunchedEffect(state.openUpdateSheetRequested) {
            if (state.openUpdateSheetRequested) {
                state.openUpdateSheetRequested = false
                updateController.openModalSheet()
            }
        }

        val isBlankPage = !state.isWebMode || state.currentUrl.isEmpty()
        val rawTopColor = when {
            isBlankPage -> colorScheme.background
            state.isWebMode && (if (state.isTabSwitcherOpen) null else state.sampledTopColorInt /* hub-guarded */) != null -> Color((if (state.isTabSwitcherOpen) null else state.sampledTopColorInt /* hub-guarded */)!!)
            else -> colorScheme.surfaceContainerLow
        }
        val targetBottomColor = when {
            !state.isWebMode || isBlankPage -> Color.Transparent
            state.sampledBottomColorInt != null -> Color(state.sampledBottomColorInt!!)
            (if (state.isTabSwitcherOpen) null else state.sampledTopColorInt /* hub-guarded */) != null -> Color((if (state.isTabSwitcherOpen) null else state.sampledTopColorInt /* hub-guarded */)!!)
            else -> colorScheme.surface
        }

        val animatedTopColor by animateColorAsState(
            targetValue = rawTopColor,
            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
            label = "verveTopStatusBarCurtain"
        )
        val animatedBottomColor by animateColorAsState(
            targetValue = targetBottomColor,
            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            label = "verveBottomCurtainColor"
        )

        if (!view.isInEditMode) {
            val isTopLight = rawTopColor.luminance() > 0.5f
            val isBottomLight = if (state.isWebMode && targetBottomColor.alpha > 0.01f) {
                targetBottomColor.luminance() > 0.5f
            } else {
                !darkTheme
            }
            SideEffect {
                val activity = view.context.findActivity() ?: return@SideEffect
                val window = activity.window ?: return@SideEffect
                val controller = WindowInsetsControllerCompat(window, view)
                controller.isAppearanceLightStatusBars = isTopLight
                controller.isAppearanceLightNavigationBars = isBottomLight
            }
        }

        NavBarInsetReporter()

        // Single-source bottom clearance: use layerYOffset when BOTTOM_CHIN is active (< 0),
        // otherwise use layout-phase WindowInsets.navigationBars.union(WindowInsets.ime) so
        // keyboard animations never trigger recomposition.
        val chinOffsetPx = if (state.toolbarLayerYOffsetPx < 0) -state.toolbarLayerYOffsetPx else 0
        val baseBottomOffsetPx = if (chinOffsetPx > 0) chinOffsetPx else state.navBarBottomInsetPx
        val imeBottomPx = maxOf(WindowInsets.ime.getBottom(density), state.imeBottomInsetPx)
        val totalBottomClearancePx = maxOf(baseBottomOffsetPx, imeBottomPx)
        val totalBottomClearanceDp = with(density) { totalBottomClearancePx.toDp() }
        val stripHeightDp = with(density) { (baseBottomOffsetPx + state.measuredToolbarHeightPx).toDp() }

        Box(modifier = Modifier.fillMaxSize()) {
            if (isBlankPage && !state.isTabSwitcherOpen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colorScheme.background)
                )
            }

            // Top safe-area curtain anchored flush to y = 0
            if (!state.isFullscreen) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .windowInsetsTopHeight(WindowInsets.statusBars)
                        .background(animatedTopColor)
                )
            }

            if (isToolbarVisible) {
                // Opaque bottom strip only when a fixed bottom bar is active (Step 2);
                // on normal pages keep the bottom full-bleed so content shows behind the pill.
                if (state.isWebMode && state.hasFixedBottomBar && stripHeightDp > 0.dp) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(stripHeightDp)
                            .background(animatedBottomColor.copy(alpha = 1.0f))
                    )
                }

                // Floating bottom toolbar positioned above chin/nav bar or IME
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = totalBottomClearanceDp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { size ->
                                if (!isSearchFocused && size.height > 0) {
                                    VerveOverlayHost.onMeasuredToolbarHeightChanged(size.height)
                                }
                            }
                            .padding(bottom = 12.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        val activePageSeedColor = if (
                            state.isWebMode &&
                            !isBlankPage &&
                            !state.isIncognito
                        ) {
                            state.activePageSeedColorInt?.let { Color(it) }
                        } else {
                            null
                        }
                        val targetToolbarColorScheme = if (activePageSeedColor != null) {
                            val toolbarStyle = if (themeStyle == AppThemeStyle.SYSTEM) {
                                AppThemeStyle.TONAL_SPOT
                            } else {
                                themeStyle
                            }
                            val toolbarSpec = if (themeStyle == AppThemeStyle.SYSTEM) {
                                ColorSpec.SpecVersion.SPEC_2021
                            } else {
                                null
                            }
                            rememberVerveColorScheme(
                                seed = activePageSeedColor,
                                style = toolbarStyle,
                                dark = darkTheme,
                                tertiarySeed = activePageSeedColor,
                                isIncognito = false,
                                specVersionOverride = toolbarSpec,
                            )
                        } else {
                            colorScheme
                        }
                        val animatedToolbarColorScheme = rememberAnimatedColorScheme(
                            target = targetToolbarColorScheme,
                            durationMillis = 300,
                        )

                        MaterialTheme(colorScheme = animatedToolbarColorScheme) {
                            ExpressiveBottomToolbar(
                            inputText = inputText,
                            onInputTextChange = { inputText = it },
                            onUrlSubmitted = { query -> actions.onNavigate(query) },
                            onTabSwitcherClick = { actions.onOpenTabSwitcher() },
                            isThemeLoading = isThemeLoading,
                            onThemeAnimationCompleted = { isThemeLoading = false },
                            currentUrl = state.currentUrl,
                            isWebMode = state.isWebMode,
                            isCollapsed = isCollapsed,
                            isSearchFocused = isSearchFocused,
                            isPageLoading = state.isPageLoading,
                            isIncognito = state.isIncognito,
                            canSwipeToLeftTab = state.canSwipeLeft,
                            canSwipeToRightTab = state.canSwipeRight,
                            bottomWindowInsets = WindowInsets(0, 0, 0, 0),
                            onSearchFocusChanged = { focused -> isSearchFocused = focused },
                            onCollapsedChange = { collapsed ->
                                isCollapsed = collapsed
                                VerveOverlayHost.requestBottomBarRescan()
                            },
                            onSwipeToLeftTab = { actions.onSwipeToAdjacentTab(-1) },
                            onSwipeToRightTab = { actions.onSwipeToAdjacentTab(1) },
                            onToggleIncognito = { actions.onToggleIncognito() },
                            onLeftActionClick = { actions.onLeftAction() },
                            onRefreshClick = { actions.onRefresh() },
                            onStopLoadingClick = { actions.onStopLoading() }
                            )
                        }
                    }
                }
            }
        }

        VerveAppUpdateSheet(
            state = updateController.uiState,
            onDismiss = { updateController.dismissSheet() },
            onCheckAgain = {
                updateController.checkForUpdates(
                    openSheetIfAvailable = true,
                    openSheetAlways = true,
                )
            },
            onDownloadClick = { updateController.startDownload() },
            onCancelDownload = { updateController.cancelDownload() },
            onInstallClick = { updateController.installOrRequestPermission() },
        )
    }
}

@Composable
private fun NavBarInsetReporter() {
    val density = LocalDensity.current
    val navBottomPx = WindowInsets.navigationBars.getBottom(density)
    LaunchedEffect(navBottomPx) {
        VerveOverlayHost.onNavBarBottomInsetChanged(navBottomPx)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
