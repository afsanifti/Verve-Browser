package org.chromium.chrome.browser.verve.ui

import org.chromium.chrome.browser.verve.update.VerveUpdateJobService

import android.app.Activity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Trace
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowCompat
import org.chromium.chrome.browser.browser_controls.BottomControlsStacker
import org.chromium.chrome.browser.verve.ui.theme.VerveCompositorSample
import org.chromium.chrome.browser.verve.ui.theme.sampleCompositorFrame
import org.chromium.content_public.browser.WebContents

@Stable
class VerveUiState {
    var activeTabId by mutableIntStateOf(-1)
    var currentUrl by mutableStateOf("")
    var isWebMode by mutableStateOf(false)
    var isPageLoading by mutableStateOf(false)
    var isIncognito by mutableStateOf(false)
    var tabCount by mutableIntStateOf(1)
    var canSwipeLeft by mutableStateOf(false)
    var canSwipeRight by mutableStateOf(false)
    var sampledTopColorInt by mutableStateOf<Int?>(null)
    var sampledBottomColorInt by mutableStateOf<Int?>(null)
    var hasFixedBottomBar by mutableStateOf(false)
    var bottomBarDebugReason by mutableStateOf("init")
    var isFullscreen by mutableStateOf(false)
    var isTabSwitcherOpen by mutableStateOf(false)
    var isWebTextInputFocused by mutableStateOf(false)
    var toolbarLayerYOffsetPx by mutableIntStateOf(0)
    var measuredToolbarHeightPx by mutableIntStateOf(0)
    var navBarBottomInsetPx by mutableIntStateOf(0)
    var imeBottomInsetPx by mutableIntStateOf(0)
    var openUpdateSheetRequested by mutableStateOf(false)
    val tabPageSeedColors = mutableStateMapOf<Int, Int>()

    val activePageSeedColorInt: Int?
        get() = if (isWebMode && activeTabId != -1) tabPageSeedColors[activeTabId] else null
}

@Stable
interface VerveBrowserActions {
    fun onNavigate(urlOrQuery: String)
    fun onRefresh()
    fun onStopLoading()
    fun onOpenTabSwitcher()
    fun onLeftAction()
    fun onToggleIncognito()
    fun onSwipeToAdjacentTab(delta: Int)
}

object VerveOverlayHost {
    private data class PendingTabState(
        val tabId: Int,
        val url: String,
        val isWebMode: Boolean,
        val isLoading: Boolean,
        val isIncognito: Boolean,
        val tabCount: Int,
        val canSwipeLeft: Boolean,
        val canSwipeRight: Boolean,
    )

    @JvmField val uiState = VerveUiState()
    private val toolbarLayer = VerveToolbarLayer(uiState)
    fun interface NtpBottomPaddingListener {
        fun onBottomPaddingChanged(heightPx: Int)
    }

    private var ntpBottomPaddingCallback: NtpBottomPaddingListener? = null
    private var attachedActivityRef: java.lang.ref.WeakReference<Activity>? = null
    private var activeWebContentsRef: java.lang.ref.WeakReference<WebContents>? = null
    private var lastSentRootScrollerBottomInsetPx: Int = -1
    private var pendingTabState: PendingTabState? = null
    private var firstCompositionLogged = false
    private var firstFrameLogged = false

    @JvmStatic
    @Suppress("DEPRECATION")
    fun configureEdgeToEdgeWindow(activity: Activity) {
        val window = activity.window ?: return
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
    }

    @JvmStatic
    fun attach(activity: Activity, controlContainer: View?, actions: VerveBrowserActions) {
        configureEdgeToEdgeWindow(activity)
        if (attachedActivityRef?.get() === activity) return
        Trace.beginSection("Verve.attach")
        Trace.beginAsyncSection("Verve.attachToFirstFrame", 0)
        try {
            val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content)
            val decorRoot = (activity.window?.decorView as? ViewGroup) ?: contentRoot ?: return
            attachedActivityRef = java.lang.ref.WeakReference(activity)
            VerveUpdateJobService.schedule(activity)
            handleIntent(activity.intent)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                androidx.core.content.ContextCompat.checkSelfPermission(
                    activity,
                    android.Manifest.permission.POST_NOTIFICATIONS,
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                val prefs = activity.getSharedPreferences(
                    "verve_update_prefs",
                    android.content.Context.MODE_PRIVATE,
                )
                if (!prefs.getBoolean("asked_notification_permission", false)) {
                    prefs.edit().putBoolean("asked_notification_permission", true).apply()
                    androidx.core.app.ActivityCompat.requestPermissions(
                        activity,
                        arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                        40921,
                    )
                }
            }
            firstCompositionLogged = false
            firstFrameLogged = false
            pendingTabState?.let { applyTabState(it) }
            suppressNativeBar(controlContainer)

            Trace.beginSection("Verve.createComposeView")
            val composeView = try {
                ComposeView(activity).apply {
                    fitsSystemWindows = false
                    translationZ = 100f
                    setViewCompositionStrategy(
                        ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed
                    )
                    setContent {
                        val isFirst = !firstCompositionLogged
                        if (isFirst) {
                            firstCompositionLogged = true
                            Trace.beginSection("Verve.firstComposition")
                        }
                        VerveBrowserOverlay(state = uiState, actions = actions)
                        if (isFirst) {
                            Trace.endSection()
                        }
                    }
                }
            } finally {
                Trace.endSection()
            }

            composeView.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (!firstFrameLogged) {
                        firstFrameLogged = true
                        Trace.beginSection("Verve.firstPreDraw")
                        Trace.endSection()
                        Trace.endAsyncSection("Verve.attachToFirstFrame", 0)
                    }
                    composeView.viewTreeObserver.removeOnPreDrawListener(this)
                    return true
                }
            })

            val params = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.BOTTOM
            )
            Trace.beginSection("Verve.addComposeView")
            try {
                decorRoot.addView(composeView, params)
            val syncImeInset = {
                val imeBottom = ViewCompat.getRootWindowInsets(composeView)
                    ?.getInsets(WindowInsetsCompat.Type.ime())
                    ?.bottom ?: 0
                if (uiState.imeBottomInsetPx != imeBottom) {
                    uiState.imeBottomInsetPx = imeBottom
                }
            }
            ViewCompat.setOnApplyWindowInsetsListener(composeView) { _, insets ->
                syncImeInset()
                insets
            }
            composeView.viewTreeObserver.addOnGlobalLayoutListener { syncImeInset() }
            ViewCompat.requestApplyInsets(composeView)
            } finally {
                Trace.endSection()
            }
        } finally {
            Trace.endSection()
        }
    }

    @JvmStatic
    @JvmOverloads
    fun updateTabState(
        url: String,
        isWebMode: Boolean,
        isLoading: Boolean,
        isIncognito: Boolean,
        tabCount: Int,
        canSwipeLeft: Boolean,
        canSwipeRight: Boolean,
        tabId: Int = -1,
    ) {
        val snapshot = PendingTabState(
            tabId = tabId,
            url = url,
            isWebMode = isWebMode,
            isLoading = isLoading,
            isIncognito = isIncognito,
            tabCount = tabCount,
            canSwipeLeft = canSwipeLeft,
            canSwipeRight = canSwipeRight,
        )
        if (snapshot == pendingTabState) return

        Trace.beginSection("Verve.updateTabState")
        try {
            pendingTabState = snapshot
            applyTabState(snapshot)
            syncToolbarLayer()
        } finally {
            Trace.endSection()
        }
    }

    private var consecutiveNoBarChecks = 0
    private var lastBottomBarTabUrl = ""

    @JvmStatic
    fun resetBottomBarDetection(url: String) {
        if (lastBottomBarTabUrl != url) {
            lastBottomBarTabUrl = url
            consecutiveNoBarChecks = 0
            if (uiState.hasFixedBottomBar) {
                uiState.hasFixedBottomBar = false
                uiState.bottomBarDebugReason = "nav-reset"
                android.util.Log.i("VerveBottomBar", "RESET -> fullscreen for " + url)
                syncToolbarLayer()
            }
        }
    }

    @JvmStatic
    fun isPageLiftedForBottomBar(): Boolean =
        uiState.isWebMode && uiState.hasFixedBottomBar

    @JvmStatic
    fun getLiftedClearancePx(): Int {
        if (!isPageLiftedForBottomBar()) return 0
        return uiState.measuredToolbarHeightPx + uiState.navBarBottomInsetPx
    }

    @JvmStatic
    fun reportBottomBarScanResult(detected: Boolean, reason: String): Boolean {
        if (detected) {
            consecutiveNoBarChecks = 0
            uiState.bottomBarDebugReason = reason
            if (!uiState.hasFixedBottomBar) {
                uiState.hasFixedBottomBar = true
                android.util.Log.i("VerveBottomBar", "LIFT: " + reason)
                syncToolbarLayer()
            }
            return false
        } else {
            if (!uiState.hasFixedBottomBar) {
                consecutiveNoBarChecks = 0
                uiState.bottomBarDebugReason = reason
                return false
            }
            consecutiveNoBarChecks++
            uiState.bottomBarDebugReason = "miss#" + consecutiveNoBarChecks + ":" + reason
            android.util.Log.i("VerveBottomBar", "NO-BAR #" + consecutiveNoBarChecks + ": " + reason)
            if (consecutiveNoBarChecks >= 2) {
                consecutiveNoBarChecks = 0
                uiState.hasFixedBottomBar = false
                android.util.Log.i("VerveBottomBar", "FULLSCREEN: " + reason)
                syncToolbarLayer()
                return false
            }
            return true
        }
    }

    @JvmStatic
    fun getTabPageSeedColor(tabId: Int): Int? =
        if (tabId != -1) uiState.tabPageSeedColors[tabId] else null

    @JvmStatic
    fun updateTabPageSeedColor(tabId: Int, seedColorInt: Int) {
        if (tabId == -1) return
        if (uiState.tabPageSeedColors[tabId] != seedColorInt) {
            uiState.tabPageSeedColors[tabId] = seedColorInt
        }
    }

    @JvmStatic
    fun clearTabPageSeedColor(tabId: Int) {
        if (tabId != -1) {
            uiState.tabPageSeedColors.remove(tabId)
        }
    }

    @JvmStatic
    fun sampleCompositorBitmap(bitmap: Bitmap?): VerveCompositorSample? {
        if (bitmap == null || bitmap.isRecycled || bitmap.width < 8 || bitmap.height < 8) {
            return null
        }
        return sampleCompositorFrame(bitmap)
    }

    @JvmStatic
    fun applyCompositorEdgeColors(topColorInt: Int?, bottomColorInt: Int?) {
        val nextTop = topColorInt ?: uiState.sampledTopColorInt
        val nextBottom = bottomColorInt ?: uiState.sampledBottomColorInt
        val topChanged = nextTop != uiState.sampledTopColorInt &&
            (nextTop == null || uiState.sampledTopColorInt == null ||
                colorDistanceSq(nextTop, uiState.sampledTopColorInt!!) >= 324)
        val bottomChanged = nextBottom != uiState.sampledBottomColorInt &&
            (nextBottom == null || uiState.sampledBottomColorInt == null ||
                colorDistanceSq(nextBottom, uiState.sampledBottomColorInt!!) >= 324)
        if (topChanged || bottomChanged) {
            updateEdgeColors(
                if (topChanged) nextTop else uiState.sampledTopColorInt,
                if (bottomChanged) nextBottom else uiState.sampledBottomColorInt,
                uiState.hasFixedBottomBar,
            )
        }
    }

    private fun colorDistanceSq(c1: Int, c2: Int): Int {
        val dr = Color.red(c1) - Color.red(c2)
        val dg = Color.green(c1) - Color.green(c2)
        val db = Color.blue(c1) - Color.blue(c2)
        return dr * dr + dg * dg + db * db
    }

    @JvmStatic
    fun updateEdgeColors(topColorInt: Int?, bottomColorInt: Int?, hasFixedBottomBar: Boolean) {
        uiState.sampledTopColorInt = topColorInt
        uiState.sampledBottomColorInt = bottomColorInt
        toolbarLayer.notifyColorChanged()
    }

    @JvmStatic
    fun attachBottomControlsStacker(stacker: BottomControlsStacker) {
        stacker.setVerveOverlayActive(true)
        toolbarLayer.attach(stacker)
        syncToolbarLayer()
    }

    @JvmStatic
    fun detachBottomControlsStacker() {
        toolbarLayer.detach()
    }

    @JvmStatic
    fun setFullscreen(fullscreen: Boolean) {
        if (uiState.isFullscreen == fullscreen) return
        uiState.isFullscreen = fullscreen
        syncToolbarLayer()
    }

    @JvmStatic
    fun setTabSwitcherOpen(open: Boolean) {
        if (uiState.isTabSwitcherOpen == open) return
        uiState.isTabSwitcherOpen = open
        syncToolbarLayer()
    }

    @JvmStatic
    fun setWebTextInputFocused(focused: Boolean) {
        if (uiState.isWebTextInputFocused == focused) return
        uiState.isWebTextInputFocused = focused
        syncToolbarLayer()
    }

    @JvmStatic
    fun onMeasuredToolbarHeightChanged(heightPx: Int) {
        val clamped = heightPx.coerceAtLeast(0)
        if (uiState.measuredToolbarHeightPx == clamped) return
        uiState.measuredToolbarHeightPx = clamped
        syncToolbarLayer()
        ntpBottomPaddingCallback?.onBottomPaddingChanged(clamped)
    }

    @JvmStatic
    fun onNavBarBottomInsetChanged(insetPx: Int) {
        val clamped = insetPx.coerceAtLeast(0)
        if (uiState.navBarBottomInsetPx == clamped) return
        uiState.navBarBottomInsetPx = clamped
        syncToolbarLayer()
    }

    @JvmStatic
    fun setActiveWebContents(webContents: WebContents?) {
        val current = activeWebContentsRef?.get()
        if (current === webContents) {
            syncToolbarLayer()
            return
        }
        if (current != null && !current.isDestroyed && lastSentRootScrollerBottomInsetPx > 0) {
            current.setRootScrollerBottomInset(0)
        }
        activeWebContentsRef = if (webContents != null) {
            java.lang.ref.WeakReference(webContents)
        } else {
            null
        }
        lastSentRootScrollerBottomInsetPx = -1
        syncToolbarLayer()
    }

    fun interface BottomBarRescanListener {
        fun onBottomBarRescanRequested()
    }

    private var bottomBarRescanListener: BottomBarRescanListener? = null

    @JvmStatic
    fun setBottomBarRescanListener(listener: BottomBarRescanListener?) {
        bottomBarRescanListener = listener
    }

    @JvmStatic
    fun requestBottomBarRescan() {
        bottomBarRescanListener?.onBottomBarRescanRequested()
    }

    @JvmStatic
    fun setNtpBottomPaddingCallback(callback: NtpBottomPaddingListener?) {
        ntpBottomPaddingCallback = callback
        if (callback != null && uiState.measuredToolbarHeightPx > 0) {
            callback.onBottomPaddingChanged(uiState.measuredToolbarHeightPx)
        }
    }

    @JvmStatic
    fun clearNtpBottomPaddingCallback(callback: NtpBottomPaddingListener) {
        if (ntpBottomPaddingCallback === callback) {
            ntpBottomPaddingCallback = null
        }
    }

    private fun syncToolbarLayer() {
        val isToolbarVisible =
            !uiState.isFullscreen &&
                !uiState.isTabSwitcherOpen &&
                !uiState.isWebTextInputFocused
        val totalBarHeightPx = uiState.measuredToolbarHeightPx + uiState.navBarBottomInsetPx
        val isLayerVisible =
            uiState.isWebMode &&
                isToolbarVisible &&
                uiState.hasFixedBottomBar &&
                uiState.measuredToolbarHeightPx > 0
        toolbarLayer.updateState(totalBarHeightPx, isLayerVisible)

        val activeWc = activeWebContentsRef?.get()
        if (activeWc == null || activeWc.isDestroyed) {
            lastSentRootScrollerBottomInsetPx = -1
            return
        }
        val effectiveBottomScrollInsetPx =
            if (uiState.isWebMode && isToolbarVisible && !isLayerVisible) {
                totalBarHeightPx
            } else {
                0
            }
        if (effectiveBottomScrollInsetPx != lastSentRootScrollerBottomInsetPx) {
            lastSentRootScrollerBottomInsetPx = effectiveBottomScrollInsetPx
            activeWc.setRootScrollerBottomInset(effectiveBottomScrollInsetPx)
        }
    }

    private fun applyTabState(state: PendingTabState) {
        uiState.activeTabId = state.tabId
        uiState.currentUrl = state.url
        uiState.isWebMode = state.isWebMode
        uiState.isPageLoading = state.isLoading
        uiState.isIncognito = state.isIncognito
        uiState.tabCount = state.tabCount
        uiState.canSwipeLeft = state.canSwipeLeft
        uiState.canSwipeRight = state.canSwipeRight
    }

    @JvmStatic
    fun handleIntent(intent: android.content.Intent?) {
        val extra = org.chromium.chrome.browser.verve.update
            .VerveUpdateNotificationHelper.EXTRA_OPEN_UPDATE_SHEET
        if (intent?.getBooleanExtra(extra, false) == true) {
            intent.removeExtra(extra)
            uiState.openUpdateSheetRequested = true
        }
    }

    @JvmStatic
    fun openUpdateSheet() {
        uiState.openUpdateSheetRequested = true
    }

    private fun suppressNativeBar(bar: View?) {
        bar ?: return
        val collapse = {
            bar.visibility = View.INVISIBLE
            bar.alpha = 0f
            bar.translationY = 10000f
            bar.isEnabled = false
            bar.minimumHeight = 0
            val lp = bar.layoutParams
            if (lp != null && lp.height != 0) {
                lp.height = 0
                bar.layoutParams = lp
            }
        }
        collapse()
        bar.viewTreeObserver.addOnGlobalLayoutListener { collapse() }
    }
}
