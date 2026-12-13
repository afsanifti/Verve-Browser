package org.chromium.chrome.browser.verve.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsControllerCompat
import org.chromium.chrome.browser.verve.ui.searchpill.ExpressiveBottomToolbar

@Composable
fun VerveBrowserOverlay(
    state: VerveUiState,
    actions: VerveBrowserActions
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val darkTheme = isSystemInDarkTheme()
    val colorScheme = remember(darkTheme, state.isIncognito) {
        when {
            state.isIncognito -> darkColorScheme()
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && darkTheme -> dynamicDarkColorScheme(context)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> dynamicLightColorScheme(context)
            darkTheme -> darkColorScheme()
            else -> lightColorScheme()
        }
    }

    var inputText by remember { mutableStateOf("") }
    var isCollapsed by remember { mutableStateOf(false) }
    var isSearchFocused by remember { mutableStateOf(false) }
    var isThemeLoading by remember { mutableStateOf(false) }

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

    LaunchedEffect(isToolbarVisible) {
        if (!isToolbarVisible && isSearchFocused) {
            isSearchFocused = false
        }
    }

    MaterialTheme(colorScheme = colorScheme) {
        val rawTopColor = if (state.isWebMode && state.sampledTopColorInt != null) {
            Color(state.sampledTopColorInt!!)
        } else {
            colorScheme.surfaceContainerLow
        }
        val targetBottomColor = when {
            !state.isWebMode -> Color.Transparent
            state.sampledBottomColorInt != null -> Color(state.sampledBottomColorInt!!)
            state.sampledTopColorInt != null -> Color(state.sampledTopColorInt!!)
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
        val chinOffsetDp = with(density) { chinOffsetPx.toDp() }
        val baseBottomOffsetPx = if (chinOffsetPx > 0) chinOffsetPx else state.navBarBottomInsetPx
        val stripHeightDp = with(density) { (baseBottomOffsetPx + state.measuredToolbarHeightPx).toDp() }

        Box(modifier = Modifier.fillMaxSize()) {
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

                // Floating bottom toolbar positioned above chin/nav bar or IME in layout phase
                val bottomClearanceModifier = if (chinOffsetPx > 0) {
                    Modifier
                        .padding(bottom = chinOffsetDp)
                        .windowInsetsPadding(WindowInsets.ime)
                } else {
                    Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .then(bottomClearanceModifier),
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
                            .padding(bottom = 16.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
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
