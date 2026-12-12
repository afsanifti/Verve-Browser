package org.chromium.chrome.browser.verve.ui

import android.app.Activity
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowCompat

@Stable
class VerveUiState {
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
        val url: String,
        val isWebMode: Boolean,
        val isLoading: Boolean,
        val isIncognito: Boolean,
        val tabCount: Int,
        val canSwipeLeft: Boolean,
        val canSwipeRight: Boolean,
    )

    @JvmField val uiState = VerveUiState()
    private var attachedActivityRef: java.lang.ref.WeakReference<Activity>? = null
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
            } finally {
                Trace.endSection()
            }
        } finally {
            Trace.endSection()
        }
    }

    @JvmStatic
    fun updateTabState(
        url: String,
        isWebMode: Boolean,
        isLoading: Boolean,
        isIncognito: Boolean,
        tabCount: Int,
        canSwipeLeft: Boolean,
        canSwipeRight: Boolean
    ) {
        val snapshot = PendingTabState(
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
        } finally {
            Trace.endSection()
        }
    }

    @JvmStatic
    fun updateEdgeColors(topColorInt: Int?, bottomColorInt: Int?, hasFixedBottomBar: Boolean) {
        uiState.sampledTopColorInt = topColorInt
        uiState.sampledBottomColorInt = bottomColorInt
        uiState.hasFixedBottomBar = hasFixedBottomBar
    }

    private fun applyTabState(state: PendingTabState) {
        uiState.currentUrl = state.url
        uiState.isWebMode = state.isWebMode
        uiState.isPageLoading = state.isLoading
        uiState.isIncognito = state.isIncognito
        uiState.tabCount = state.tabCount
        uiState.canSwipeLeft = state.canSwipeLeft
        uiState.canSwipeRight = state.canSwipeRight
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
