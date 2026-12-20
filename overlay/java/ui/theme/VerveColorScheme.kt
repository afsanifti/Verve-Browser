package org.chromium.chrome.browser.verve.ui.theme

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.material3.dynamicColorScheme
import org.chromium.chrome.browser.night_mode.GlobalNightModeStateProviderHolder
import org.chromium.chrome.browser.night_mode.NightModeStateProvider
import org.chromium.chrome.browser.night_mode.NightModeUtils
import org.chromium.chrome.browser.night_mode.ThemeType

@Immutable
data class WallpaperSeeds(
    val primary: Color,
    val secondary: Color,
)

@Composable
fun rememberChromeIsDarkTheme(): Boolean {
    val systemDark = isSystemInDarkTheme()
    var nightModeTick by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        val provider = GlobalNightModeStateProviderHolder.getInstance()
        val observer = NightModeStateProvider.Observer { nightModeTick++ }
        provider.addObserver(observer)
        onDispose { provider.removeObserver(observer) }
    }

    return remember(systemDark, nightModeTick) {
        when (NightModeUtils.getThemeSetting()) {
            ThemeType.LIGHT -> false
            ThemeType.DARK -> true
            else -> systemDark
        }
    }
}

@Composable
fun rememberWallpaperSeeds(): WallpaperSeeds? {
    val appContext = LocalContext.current.applicationContext
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null

    var seeds by remember(appContext) {
        mutableStateOf(readSystemWallpaperSeeds(appContext))
    }

    DisposableEffect(appContext) {
        val wallpaperManager = WallpaperManager.getInstance(appContext)
        val listener = WallpaperManager.OnColorsChangedListener { colors, which ->
            if ((which and WallpaperManager.FLAG_SYSTEM) != 0) {
                seeds = colors?.toWallpaperSeeds() ?: readSystemWallpaperSeeds(appContext)
            }
        }
        wallpaperManager.addOnColorsChangedListener(listener, Handler(Looper.getMainLooper()))
        onDispose {
            wallpaperManager.removeOnColorsChangedListener(listener)
        }
    }

    return seeds
}

fun buildVerveColorScheme(
    context: Context,
    seed: Color?,
    style: AppThemeStyle,
    dark: Boolean,
    tertiarySeed: Color? = null,
    isIncognito: Boolean = false,
    specVersionOverride: ColorSpec.SpecVersion? = null,
): ColorScheme {
    if (isIncognito) {
        return darkColorScheme()
    }

    if (style == AppThemeStyle.SYSTEM) {
        return systemColorScheme(context, dark)
    }

    val effectiveSeed = seed ?: fallbackSeedColor(context)
    val effectiveTertiarySeed = tertiarySeed ?: fallbackTertiarySeedColor(context) ?: effectiveSeed

    val paletteStyle: PaletteStyle = when (style) {
        AppThemeStyle.SYSTEM -> PaletteStyle.TonalSpot
        AppThemeStyle.TONAL_SPOT -> PaletteStyle.TonalSpot
        AppThemeStyle.VIBRANT -> PaletteStyle.Vibrant
        AppThemeStyle.EXPRESSIVE -> PaletteStyle.Expressive
        AppThemeStyle.NEUTRAL -> PaletteStyle.Neutral
        AppThemeStyle.CMF -> PaletteStyle.Cmf(effectiveTertiarySeed)
        AppThemeStyle.MONOCHROME -> PaletteStyle.Monochrome
    }

    val specVersion = specVersionOverride ?: if (style == AppThemeStyle.CMF) {
        ColorSpec.SpecVersion.SPEC_2026
    } else {
        ColorSpec.SpecVersion.SPEC_2025
    }

    return dynamicColorScheme(
        seedColor = effectiveSeed,
        isDark = dark,
        isAmoled = false,
        style = paletteStyle,
        specVersion = specVersion,
    )
}

@Composable
fun rememberVerveColorScheme(
    seed: Color?,
    style: AppThemeStyle,
    dark: Boolean,
    tertiarySeed: Color? = null,
    isIncognito: Boolean = false,
    specVersionOverride: ColorSpec.SpecVersion? = null,
): ColorScheme {
    val context = LocalContext.current
    return remember(context, seed, style, dark, tertiarySeed, isIncognito, specVersionOverride) {
        buildVerveColorScheme(
            context = context,
            seed = seed,
            style = style,
            dark = dark,
            tertiarySeed = tertiarySeed,
            isIncognito = isIncognito,
            specVersionOverride = specVersionOverride,
        )
    }
}


data class VerveCompositorSample(
    val topEdgeColorInt: Int?,
    val bottomEdgeColorInt: Int?,
    val pageSeedColorInt: Int?,
)

fun sampleCompositorFrame(bitmap: Bitmap): VerveCompositorSample {
    val w = bitmap.width
    val h = bitmap.height
    if (w < 8 || h < 8) {
        return VerveCompositorSample(null, null, null)
    }
    val topEdge = extractHorizontalBandColor(bitmap, startFraction = 0.01f, endFraction = 0.06f)
    val bottomEdge = extractHorizontalBandColor(bitmap, startFraction = 0.93f, endFraction = 0.99f)
    val seed = extractDominantChromaticSeed(bitmap, topEdge, bottomEdge)
    return VerveCompositorSample(
        topEdgeColorInt = topEdge,
        bottomEdgeColorInt = bottomEdge,
        pageSeedColorInt = seed,
    )
}

private fun extractHorizontalBandColor(
    bitmap: Bitmap,
    startFraction: Float,
    endFraction: Float,
): Int? {
    val w = bitmap.width
    val h = bitmap.height
    val y0 = (h * startFraction).toInt().coerceIn(0, h - 1)
    val y1 = (h * endFraction).toInt().coerceIn(y0, h - 1)
    val yMid = (y0 + y1) / 2
    val rows = intArrayOf(y0, yMid, y1)

    val counts = HashMap<Int, Int>(32)
    val sumR = HashMap<Int, Long>(32)
    val sumG = HashMap<Int, Long>(32)
    val sumB = HashMap<Int, Long>(32)

    val steps = 28
    for (row in rows) {
        for (i in 1 until steps) {
            val x = (w * i) / steps
            val px = bitmap.getPixel(x, row)
            if (android.graphics.Color.alpha(px) < 220) continue
            val r = android.graphics.Color.red(px)
            val g = android.graphics.Color.green(px)
            val b = android.graphics.Color.blue(px)
            val key = ((r shr 3) shl 10) or ((g shr 3) shl 5) or (b shr 3)
            counts[key] = (counts[key] ?: 0) + 1
            sumR[key] = (sumR[key] ?: 0L) + r
            sumG[key] = (sumG[key] ?: 0L) + g
            sumB[key] = (sumB[key] ?: 0L) + b
        }
    }

    var bestKey = -1
    var bestCount = 0
    for ((k, c) in counts) {
        if (c > bestCount) {
            bestCount = c
            bestKey = k
        }
    }
    if (bestKey == -1 || bestCount < 4) return null
    val avgR = (sumR[bestKey]!! / bestCount).toInt().coerceIn(0, 255)
    val avgG = (sumG[bestKey]!! / bestCount).toInt().coerceIn(0, 255)
    val avgB = (sumB[bestKey]!! / bestCount).toInt().coerceIn(0, 255)
    return android.graphics.Color.rgb(avgR, avgG, avgB)
}

private fun extractDominantChromaticSeed(
    bitmap: Bitmap,
    topEdge: Int?,
    bottomEdge: Int?,
): Int? {
    if (topEdge != null && isUsablePageSeedColor(topEdge)) return topEdge
    if (bottomEdge != null && isUsablePageSeedColor(bottomEdge)) return bottomEdge

    val w = bitmap.width
    val h = bitmap.height
    val weights = HashMap<Int, Float>(48)
    val sumR = HashMap<Int, Double>(48)
    val sumG = HashMap<Int, Double>(48)
    val sumB = HashMap<Int, Double>(48)
    val hsv = FloatArray(3)

    val cols = 20
    val rows = 24
    for (ri in 0 until rows) {
        val yFrac = 0.02f + (0.72f * ri / (rows - 1))
        val y = (h * yFrac).toInt().coerceIn(0, h - 1)
        val regionWeight = if (yFrac < 0.24f) 1.6f else 1.0f
        for (ci in 1 until cols) {
            val x = (w * ci) / cols
            val px = bitmap.getPixel(x, y)
            if (!isUsablePageSeedColor(px)) continue
            android.graphics.Color.colorToHSV(px, hsv)
            val weight = regionWeight * (1.0f + hsv[1] * 2.2f)
            val r = android.graphics.Color.red(px)
            val g = android.graphics.Color.green(px)
            val b = android.graphics.Color.blue(px)
            val key = ((r shr 3) shl 10) or ((g shr 3) shl 5) or (b shr 3)
            weights[key] = (weights[key] ?: 0f) + weight
            sumR[key] = (sumR[key] ?: 0.0) + r * weight
            sumG[key] = (sumG[key] ?: 0.0) + g * weight
            sumB[key] = (sumB[key] ?: 0.0) + b * weight
        }
    }

    var bestKey = -1
    var bestWeight = 0f
    for ((k, wt) in weights) {
        if (wt > bestWeight) {
            bestWeight = wt
            bestKey = k
        }
    }
    if (bestKey == -1 || bestWeight < 2.2f) return null
    val avgR = (sumR[bestKey]!! / bestWeight).toInt().coerceIn(0, 255)
    val avgG = (sumG[bestKey]!! / bestWeight).toInt().coerceIn(0, 255)
    val avgB = (sumB[bestKey]!! / bestWeight).toInt().coerceIn(0, 255)
    val candidate = android.graphics.Color.rgb(avgR, avgG, avgB)
    return if (isUsablePageSeedColor(candidate)) candidate else null
}

fun isUsablePageSeedColor(argb: Int): Boolean {
    val alpha = (argb ushr 24) and 0xFF
    if (alpha < 200) return false
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(argb, hsv)
    val saturation = hsv[1]
    val value = hsv[2]
    val lum = Color(argb).luminance()
    // Reject black / near-black, white / near-white, and neutral / charcoal greys.
    if (value < 0.14f) return false
    if (lum < 0.025f && saturation < 0.45f) return false
    if (lum > 0.88f && saturation < 0.25f) return false
    if (value > 0.92f && saturation < 0.14f) return false
    if (saturation < 0.14f) return false
    if (value < 0.22f && saturation < 0.28f) return false
    return true
}

@Composable
fun rememberAnimatedColorScheme(
    target: ColorScheme,
    durationMillis: Int = 300,
): ColorScheme {
    val spec = remember(durationMillis) {
        tween<Color>(durationMillis = durationMillis, easing = FastOutSlowInEasing)
    }
    val primary by animateColorAsState(target.primary, spec, label = "csPrimary")
    val onPrimary by animateColorAsState(target.onPrimary, spec, label = "csOnPrimary")
    val primaryContainer by animateColorAsState(target.primaryContainer, spec, label = "csPrimaryContainer")
    val onPrimaryContainer by animateColorAsState(target.onPrimaryContainer, spec, label = "csOnPrimaryContainer")
    val inversePrimary by animateColorAsState(target.inversePrimary, spec, label = "csInversePrimary")
    val secondary by animateColorAsState(target.secondary, spec, label = "csSecondary")
    val onSecondary by animateColorAsState(target.onSecondary, spec, label = "csOnSecondary")
    val secondaryContainer by animateColorAsState(target.secondaryContainer, spec, label = "csSecondaryContainer")
    val onSecondaryContainer by animateColorAsState(target.onSecondaryContainer, spec, label = "csOnSecondaryContainer")
    val tertiary by animateColorAsState(target.tertiary, spec, label = "csTertiary")
    val onTertiary by animateColorAsState(target.onTertiary, spec, label = "csOnTertiary")
    val tertiaryContainer by animateColorAsState(target.tertiaryContainer, spec, label = "csTertiaryContainer")
    val onTertiaryContainer by animateColorAsState(target.onTertiaryContainer, spec, label = "csOnTertiaryContainer")
    val background by animateColorAsState(target.background, spec, label = "csBackground")
    val onBackground by animateColorAsState(target.onBackground, spec, label = "csOnBackground")
    val surface by animateColorAsState(target.surface, spec, label = "csSurface")
    val onSurface by animateColorAsState(target.onSurface, spec, label = "csOnSurface")
    val surfaceVariant by animateColorAsState(target.surfaceVariant, spec, label = "csSurfaceVariant")
    val onSurfaceVariant by animateColorAsState(target.onSurfaceVariant, spec, label = "csOnSurfaceVariant")
    val surfaceTint by animateColorAsState(target.surfaceTint, spec, label = "csSurfaceTint")
    val inverseSurface by animateColorAsState(target.inverseSurface, spec, label = "csInverseSurface")
    val inverseOnSurface by animateColorAsState(target.inverseOnSurface, spec, label = "csInverseOnSurface")
    val outline by animateColorAsState(target.outline, spec, label = "csOutline")
    val outlineVariant by animateColorAsState(target.outlineVariant, spec, label = "csOutlineVariant")
    val surfaceBright by animateColorAsState(target.surfaceBright, spec, label = "csSurfaceBright")
    val surfaceDim by animateColorAsState(target.surfaceDim, spec, label = "csSurfaceDim")
    val surfaceContainer by animateColorAsState(target.surfaceContainer, spec, label = "csSurfaceContainer")
    val surfaceContainerHigh by animateColorAsState(target.surfaceContainerHigh, spec, label = "csSurfaceContainerHigh")
    val surfaceContainerHighest by animateColorAsState(target.surfaceContainerHighest, spec, label = "csSurfaceContainerHighest")
    val surfaceContainerLow by animateColorAsState(target.surfaceContainerLow, spec, label = "csSurfaceContainerLow")
    val surfaceContainerLowest by animateColorAsState(target.surfaceContainerLowest, spec, label = "csSurfaceContainerLowest")

    return target.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        inversePrimary = inversePrimary,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = surfaceTint,
        inverseSurface = inverseSurface,
        inverseOnSurface = inverseOnSurface,
        outline = outline,
        outlineVariant = outlineVariant,
        surfaceBright = surfaceBright,
        surfaceDim = surfaceDim,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainerLowest = surfaceContainerLowest,
    )
}

private fun fallbackSeedColor(context: Context): Color {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicLightColorScheme(context).primary
    } else {
        Color(0xFF4C8DF6)
    }
}

private fun fallbackTertiarySeedColor(context: Context): Color? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicLightColorScheme(context).tertiary
    } else {
        null
    }
}

private fun systemColorScheme(context: Context, dark: Boolean): ColorScheme {
    return when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && dark -> dynamicDarkColorScheme(context)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
}

private fun readSystemWallpaperSeeds(context: Context): WallpaperSeeds? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null
    return runCatching {
        WallpaperManager.getInstance(context)
            .getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
            ?.toWallpaperSeeds()
    }.getOrNull()
}

private fun WallpaperColors.toWallpaperSeeds(): WallpaperSeeds {
    val primaryArgb = primaryColor.toArgb()
    val nextArgb = (secondaryColor ?: tertiaryColor ?: primaryColor).toArgb()
    return WallpaperSeeds(
        primary = Color(primaryArgb),
        secondary = Color(nextArgb),
    )
}
