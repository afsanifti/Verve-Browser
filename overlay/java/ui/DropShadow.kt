package org.chromium.chrome.browser.verve.ui

import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun Modifier.DropShadow(
    fillColor: Color,
    shadowColor: Color = Color.Black.copy(alpha = 0.25f),
    offsetX: Dp = 0.dp,
    offsetY: Dp = 2.dp,
    blurRadius: Dp = 8.dp,
    spread: Dp = 0.dp,
    cornerRadius: Dp? = null
): Modifier {
    val density = LocalDensity.current
    val frameworkPaint = remember(fillColor, shadowColor, offsetX, offsetY, blurRadius, density) {
        with(density) {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fillColor.toArgb()
                setShadowLayer(
                    blurRadius.toPx(),
                    offsetX.toPx(),
                    offsetY.toPx(),
                    shadowColor.toArgb()
                )
            }
        }
    }

    return this.drawBehind {
        val spreadPx = spread.toPx()
        val insetPx = 0.5.dp.toPx()

        drawIntoCanvas { canvas ->
            val left = -spreadPx + insetPx
            val top = -spreadPx + insetPx
            val right = size.width + spreadPx - insetPx
            val bottom = size.height + spreadPx - insetPx
            val radiusPx = cornerRadius?.toPx() ?: ((bottom - top) / 2f)

            canvas.nativeCanvas.drawRoundRect(
                left,
                top,
                right,
                bottom,
                radiusPx,
                radiusPx,
                frameworkPaint
            )
        }
    }
}
