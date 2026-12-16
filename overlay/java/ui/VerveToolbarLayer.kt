package org.chromium.chrome.browser.verve.ui

import androidx.annotation.ColorInt
import org.chromium.chrome.browser.browser_controls.BottomControlsLayer
import org.chromium.chrome.browser.browser_controls.BottomControlsStacker
import org.chromium.chrome.browser.browser_controls.BottomControlsStacker.LayerScrollBehavior
import org.chromium.chrome.browser.browser_controls.BottomControlsStacker.LayerType
import org.chromium.chrome.browser.browser_controls.BottomControlsStacker.LayerVisibility

class VerveToolbarLayer(
    private val uiState: VerveUiState,
) : BottomControlsLayer {
    private var stacker: BottomControlsStacker? = null
    private var heightPx: Int = 0
    private var visible: Boolean = false
    private var lastColor: Int? = null

    fun attach(bottomControlsStacker: BottomControlsStacker) {
        if (stacker === bottomControlsStacker) return
        detach()
        stacker = bottomControlsStacker
        bottomControlsStacker.addLayer(this)
        bottomControlsStacker.requestLayerUpdate(false)
    }

    fun detach() {
        val current = stacker ?: return
        stacker = null
        current.setVerveOverlayActive(false)
        current.removeLayer(this)
        current.requestLayerUpdate(false)
        uiState.toolbarLayerYOffsetPx = 0
    }

    fun updateState(newHeightPx: Int, isLayerVisible: Boolean) {
        val clampedHeight = newHeightPx.coerceAtLeast(0)
        if (heightPx == clampedHeight && visible == isLayerVisible) return
        heightPx = clampedHeight
        visible = isLayerVisible
        if (!visible) {
            uiState.toolbarLayerYOffsetPx = 0
        }
        stacker?.requestLayerUpdate(false)
    }

    fun notifyColorChanged() {
        val currentColor = getBackgroundColor()
        if (currentColor == lastColor) return
        lastColor = currentColor
        if (visible && currentColor != null) {
            stacker?.requestLayerUpdate(false)
        }
    }

    override fun getType(): @LayerType Int = LayerType.VERVE_BOTTOM_TOOLBAR

    override fun getScrollBehavior(): @LayerScrollBehavior Int = LayerScrollBehavior.NEVER_SCROLL_OFF

    override fun getHeight(): Int = heightPx

    override fun getLayerVisibility(): @LayerVisibility Int =
        if (visible) LayerVisibility.VISIBLE else LayerVisibility.HIDDEN

    override fun onBrowserControlsOffsetUpdate(layerYOffset: Int) {
        uiState.toolbarLayerYOffsetPx = layerYOffset
    }

    @ColorInt
    override fun getBackgroundColor(): Int? {
        val raw = uiState.sampledBottomColorInt ?: uiState.sampledTopColorInt ?: return null
        return raw or -0x1000000
    }
}
