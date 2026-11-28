package com.verve.browser.presentation.browser

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.verve.browser.data.update.UpdateNotificationHelper
import com.verve.browser.presentation.browser.components.quicktab.QuickTabsScreen
import com.verve.browser.presentation.browser.screen.BrowserBackHandler
import com.verve.browser.presentation.browser.screen.BrowserBottomProgressiveCurtain
import com.verve.browser.presentation.browser.screen.BrowserSystemBarSync
import com.verve.browser.presentation.browser.screen.BrowserTopSafeAreaCurtain
import com.verve.browser.presentation.browser.screen.BrowserWebViewport
import com.verve.browser.presentation.browser.screen.overlay.BrowserSearchOverlay
import com.verve.browser.presentation.browser.screen.rememberBrowserCurtainMetrics
import com.verve.browser.presentation.browser.screen.rememberBrowserInsetsState
import com.verve.browser.presentation.browser.util.TabThumbnailCache
import com.verve.browser.presentation.browser.util.TabWebViewPool
import com.verve.browser.presentation.history.HistoryRoute
import com.verve.browser.presentation.settings.SettingsFlow
import com.verve.browser.presentation.theme.VerveBrowserTheme
import com.verve.browser.presentation.update.AppUpdateController
import com.verve.browser.presentation.update.AppUpdateSheet
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Critically damped springs so tab-switch slides settle smoothly without bouncing
private val CarouselCommitSpring = spring<Float>(
    dampingRatio = 0.98f,
    stiffness = 440f
)

private val CarouselCancelSpring = spring<Float>(
    dampingRatio = 0.98f,
    stiffness = 380f
)

@Composable
fun BrowserScreen(
    viewModel: BrowserViewModel,
    openUpdateSheetRequested: Boolean = false,
    onUpdateSheetRequestHandled: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState: BrowserUiState by viewModel.uiState.collectAsState()
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isSettingsOpen by remember { mutableStateOf(false) }
    var isHistoryOpen by remember { mutableStateOf(false) }
    var openAboutVerveDirectly by remember { mutableStateOf(false) }
    var autoStartUpdateOnAboutVerve by remember { mutableStateOf(false) }
    var fullscreenCustomView by remember { mutableStateOf<View?>(null) }
    var fullscreenCustomViewCallback by remember {
        mutableStateOf<WebChromeClient.CustomViewCallback?>(null)
    }
    val carouselOffsetFraction = remember { Animatable(0f) }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val tabWebViewPool = remember { TabWebViewPool() }
    val thumbnailCache = remember(context) { TabThumbnailCache(context) }

    val adBlockMode by viewModel.adBlockMode.collectAsState()

    val enterFullscreenVideo: (View?, WebChromeClient.CustomViewCallback?) -> Unit = { view, callback ->
        if (view == null) {
            runCatching { callback?.onCustomViewHidden() }
        } else {
            if (fullscreenCustomView != null && fullscreenCustomView !== view) {
                runCatching { fullscreenCustomViewCallback?.onCustomViewHidden() }
            }
            fullscreenCustomView = view
            fullscreenCustomViewCallback = callback
        }
    }

    val exitFullscreenVideo: () -> Unit = {
        val callback = fullscreenCustomViewCallback
        fullscreenCustomView = null
        fullscreenCustomViewCallback = null
        runCatching { callback?.onCustomViewHidden() }
    }

    DisposableEffect(tabWebViewPool, thumbnailCache) {
        onDispose {
            exitFullscreenVideo()
            tabWebViewPool.destroyAll()
            thumbnailCache.clear()
        }
    }

    LaunchedEffect(uiState.activeTabId, uiState.isTabSwitcherOpen, isSettingsOpen, isHistoryOpen) {
        if (fullscreenCustomView != null && (uiState.isTabSwitcherOpen || isSettingsOpen || isHistoryOpen)) {
            exitFullscreenVideo()
        }
    }

    LaunchedEffect(uiState.activeTabId) {
        if (fullscreenCustomView != null) {
            exitFullscreenVideo()
        }
    }

    LaunchedEffect(Unit) {
        thumbnailCache.pruneOrphans(uiState.tabs.map { it.id }.toSet())
    }

    val updateController = remember { AppUpdateController(context, scope) }
    val updateState by updateController.uiState.collectAsState()

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            updateState.availableUpdate?.let { manifest ->
                UpdateNotificationHelper.showUpdateAvailableNotification(
                    context = context,
                    manifest = manifest
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !UpdateNotificationHelper.hasNotificationPermission(context)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val latestWebViewRef by rememberUpdatedState(webViewRef)
    val latestActiveTabId by rememberUpdatedState(uiState.activeTabId)
    val latestCurrentUrl by rememberUpdatedState(uiState.currentUrl)
    val latestIsIncognito by rememberUpdatedState(uiState.isIncognito)
    val latestIsTabSwitcherOpen by rememberUpdatedState(uiState.isTabSwitcherOpen)
    val latestIsSettingsOpen by rememberUpdatedState(isSettingsOpen)
    val latestIsHistoryOpen by rememberUpdatedState(isHistoryOpen)

    DisposableEffect(lifecycleOwner, updateController) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    updateController.checkForUpdatesOnAppOpen()
                }
                Lifecycle.Event.ON_STOP -> {
                    val activeView = latestWebViewRef
                    if (!latestIsTabSwitcherOpen &&
                        !latestIsSettingsOpen &&
                        !latestIsHistoryOpen &&
                        activeView != null &&
                        activeView.tag == latestActiveTabId &&
                        latestCurrentUrl.isNotEmpty()
                    ) {
                        thumbnailCache.captureFromWebView(
                            tabId = latestActiveTabId,
                            webView = activeView,
                            isIncognito = latestIsIncognito
                        )
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(openUpdateSheetRequested) {
        if (openUpdateSheetRequested) {
            isSettingsOpen = false
            isHistoryOpen = false
            openAboutVerveDirectly = false
            autoStartUpdateOnAboutVerve = false
            updateController.openModalSheet()
            onUpdateSheetRequestHandled()
        }
    }

    if (!isSettingsOpen && !isHistoryOpen) {
        AppUpdateSheet(
            state = updateState,
            onUpdateClick = {
                updateController.hideSheet()
                openAboutVerveDirectly = true
                autoStartUpdateOnAboutVerve = true
                isSettingsOpen = true
            },
            onDismiss = { updateController.dismissSheet() }
        )
    }

    val isOnWebPage = uiState.currentUrl.isNotEmpty()
    val defaultRegionColor = MaterialTheme.colorScheme.surfaceContainerLow
    val insetsState = rememberBrowserInsetsState()
    val curtainMetrics = rememberBrowserCurtainMetrics(
        uiState = uiState,
        isOnWebPage = isOnWebPage,
        bottomNavInsetHeightDp = insetsState.bottomNavInsetHeightDp,
        defaultRegionColor = defaultRegionColor
    )

    LaunchedEffect(isOnWebPage) {
        if (!isOnWebPage) {
            webViewRef = null
            if (fullscreenCustomView != null) {
                exitFullscreenVideo()
            }
        }
    }

    LaunchedEffect(uiState.isTabSwitcherOpen, isSettingsOpen, isHistoryOpen) {
        if (uiState.isTabSwitcherOpen || isSettingsOpen || isHistoryOpen) {
            carouselOffsetFraction.snapTo(0f)
        }
    }

    LaunchedEffect(uiState.activeTabId, uiState.currentUrl) {
        if (uiState.currentUrl.isNotEmpty()) {
            delay(2500.milliseconds)
            viewModel.onRevealTimeout()
        }
    }

    LaunchedEffect(
        uiState.activeTabId,
        uiState.currentUrl,
        uiState.isLoading,
        uiState.isTabSwitcherOpen,
        isSettingsOpen,
        isHistoryOpen
    ) {
        val activeView = webViewRef
        if (!uiState.isTabSwitcherOpen &&
            !isSettingsOpen &&
            !isHistoryOpen &&
            !uiState.isLoading &&
            uiState.currentUrl.isNotEmpty() &&
            activeView != null &&
            activeView.tag == uiState.activeTabId
        ) {
            delay(300.milliseconds)
            if (!isSettingsOpen && !isHistoryOpen && webViewRef?.tag == uiState.activeTabId) {
                thumbnailCache.captureFromWebView(
                    tabId = uiState.activeTabId,
                    webView = activeView,
                    isIncognito = uiState.isIncognito
                )
            }
        }
    }

    BrowserSystemBarSync(
        isTabSwitcherOpen = uiState.isTabSwitcherOpen || isSettingsOpen || isHistoryOpen,
        targetTopColor = curtainMetrics.targetTopColor,
        targetBottomColor = curtainMetrics.targetBottomColor
    )

    BrowserBackHandler(
        uiState = uiState,
        isOnWebPage = isOnWebPage,
        webViewRef = webViewRef,
        onClearWebViewRef = { webViewRef = null },
        tabWebViewPool = tabWebViewPool,
        thumbnailCache = thumbnailCache,
        viewModel = viewModel
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(defaultRegionColor)
    ) {
        // LAYER 1: Webpage Viewport with Chrome-style 1:1 Lateral Tab Carousel
        BrowserWebViewport(
            uiState = uiState,
            isOnWebPage = isOnWebPage,
            insetsState = insetsState,
            curtainMetrics = curtainMetrics,
            viewModel = viewModel,
            tabWebViewPool = tabWebViewPool,
            thumbnailCache = thumbnailCache,
            onWebViewCreated = { webViewRef = it },
            carouselOffsetFraction = carouselOffsetFraction.value,
            onShowCustomView = enterFullscreenVideo,
            onHideCustomView = exitFullscreenVideo
        )

        // LAYER 2A: Independent Adaptive Top Region (status bar + display cutout)
        BrowserTopSafeAreaCurtain(
            topSafeAreaHeightDp = insetsState.topSafeAreaHeightDp,
            defaultRegionColor = defaultRegionColor,
            animatedTopColor = curtainMetrics.animatedTopColor,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        // LAYER 2B: Decoupled Progressive Bottom Curtain
        BrowserBottomProgressiveCurtain(
            curtainMetrics = curtainMetrics,
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        // LAYER 3: Search Backdrop, Suggestions & Floating Bottom Toolbar
        BrowserSearchOverlay(
            uiState = uiState,
            isOnWebPage = isOnWebPage,
            bottomNavInsets = insetsState.bottomNavInsets,
            webViewRef = webViewRef,
            tabWebViewPool = tabWebViewPool,
            thumbnailCache = thumbnailCache,
            viewModel = viewModel,
            onSwipeStarted = {
                scope.launch { carouselOffsetFraction.stop() }
            },
            onSwipeFractionChanged = { fraction ->
                scope.launch { carouselOffsetFraction.snapTo(fraction) }
            },
            onSwipeCommitted = { targetTabId, direction, currentFraction ->
                scope.launch {
                    carouselOffsetFraction.snapTo(currentFraction)
                    carouselOffsetFraction.animateTo(
                        targetValue = direction.toFloat(),
                        animationSpec = CarouselCommitSpring
                    )
                    viewModel.switchToTab(targetTabId)
                    carouselOffsetFraction.snapTo(0f)
                }
            },
            onSwipeCancelled = {
                scope.launch {
                    carouselOffsetFraction.animateTo(
                        targetValue = 0f,
                        animationSpec = CarouselCancelSpring
                    )
                }
            }
        )

        // LAYER 4: Dedicated Card-Based Quick Tabs Switcher
        if (uiState.isTabSwitcherOpen) {
            QuickTabsScreen(
                tabs = uiState.tabs,
                tabStacks = uiState.tabStacks,
                activeTabId = uiState.activeTabId,
                thumbnailProvider = thumbnailCache::get,
                onBackClick = viewModel::closeTabSwitcher,
                onSelectTab = { tabId ->
                    viewModel.switchToTab(tabId)
                },
                onCloseTab = { tabId ->
                    if (webViewRef?.tag == tabId) {
                        webViewRef = null
                    }
                    viewModel.closeTab(tabId) { closedId ->
                        tabWebViewPool.resetTab(closedId)
                        thumbnailCache.remove(closedId)
                    }
                },
                onNewTabClick = {
                    webViewRef = null
                    viewModel.createNewTab()
                },
                onCreateTabStack = { tabIds, title ->
                    viewModel.createTabStack(tabIds = tabIds, title = title)
                },
                onAddTabToStack = viewModel::addTabToStack,
                onRemoveTabFromStack = viewModel::removeTabFromStack,
                onToggleStackCollapsed = viewModel::toggleStackCollapsed,
                onHistoryClick = {
                    isHistoryOpen = true
                },
                onSettingsClick = {
                    openAboutVerveDirectly = false
                    autoStartUpdateOnAboutVerve = false
                    isSettingsOpen = true
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // LAYER 5: Settings & About Verve
        if (isSettingsOpen) {
            VerveBrowserTheme(siteSeedColor = null) {
                SettingsFlow(
                    updateController = updateController,
                    adBlockMode = adBlockMode,
                    onSelectAdBlockMode = viewModel::setAdBlockMode,
                    openAboutVerveDirectly = openAboutVerveDirectly,
                    autoStartUpdate = autoStartUpdateOnAboutVerve,
                    onAutoStartUpdateHandled = { autoStartUpdateOnAboutVerve = false },
                    onExitSettings = {
                        isSettingsOpen = false
                        openAboutVerveDirectly = false
                        autoStartUpdateOnAboutVerve = false
                    },
                    onOpenUrl = { url ->
                        viewModel.onUrlSubmitted(url)
                    }
                )
            }
        }

        // LAYER 5B: Standalone Browsing History
        if (isHistoryOpen) {
            VerveBrowserTheme(siteSeedColor = null) {
                HistoryRoute(
                    onNavigateBack = { isHistoryOpen = false },
                    onOpenUrl = { url ->
                        isHistoryOpen = false
                        viewModel.closeTabSwitcher()
                        viewModel.onUrlSubmitted(url)
                    },
                    onOpenUrlInNewTab = { url ->
                        isHistoryOpen = false
                        viewModel.closeTabSwitcher()
                        webViewRef = null
                        viewModel.createNewTab(initialUrl = url, isIncognito = false)
                    }
                )
            }
        }

        // LAYER 6: HTML5 Fullscreen Video Overlay
        val activeCustomView = fullscreenCustomView
        if (activeCustomView != null) {
            BackHandler(enabled = true) {
                exitFullscreenVideo()
            }

            DisposableEffect(activeCustomView) {
                val activity = context.findActivity()
                val window = activity?.window
                val previousOrientation = activity?.requestedOrientation
                    ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

                if (window != null) {
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    controller.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                }
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR

                onDispose {
                    if (window != null) {
                        val controller = WindowCompat.getInsetsController(window, window.decorView)
                        controller.show(WindowInsetsCompat.Type.systemBars())
                    }
                    activity?.requestedOrientation = previousOrientation
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            keepScreenOn = true
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    update = { container ->
                        if (activeCustomView.parent !== container) {
                            (activeCustomView.parent as? ViewGroup)?.removeView(activeCustomView)
                            container.removeAllViews()
                            container.addView(
                                activeCustomView,
                                FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            )
                        }
                    },
                    onRelease = { container ->
                        container.keepScreenOn = false
                        container.removeAllViews()
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}