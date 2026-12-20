package org.chromium.chrome.browser.verve.ui.theme

import android.app.Activity
import android.app.WallpaperManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import org.chromium.chrome.browser.verve.ui.R as MaterialR
import com.google.android.material.color.ColorResourcesOverride
import java.util.WeakHashMap
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.chromium.chrome.browser.night_mode.NightModeUtils
import org.chromium.chrome.browser.night_mode.ThemeType

object VerveNativeThemeOverlay {
    private const val TAG = "VerveNative"

    fun interface ThemeChangeListener {
        fun onThemeChanged()
    }

    private data class AppliedState(
        val style: AppThemeStyle,
        val dark: Boolean,
    )

    private val stateLock = Any()
    private val appliedStates = WeakHashMap<Activity, AppliedState>()
    private val listeners = CopyOnWriteArraySet<ThemeChangeListener>()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var collectorStarted = false

    @JvmStatic
    fun registerListener(context: Context, listener: ThemeChangeListener) {
        listeners.add(listener)
        ensureCollector(context.applicationContext)
    }

    @JvmStatic
    fun unregisterListener(listener: ThemeChangeListener) {
        listeners.remove(listener)
    }

    @JvmStatic
    fun hasAppliedStateChanged(activity: Activity): Boolean {
        val currentStyle = VerveThemePreferences.getStyle(activity)
        val currentDark = resolveIsDark(activity)
        val previous = synchronized(stateLock) { appliedStates[activity] } ?: return false
        return previous.style != currentStyle || previous.dark != currentDark
    }

    @JvmStatic
    fun applyIfNeeded(activity: Activity): Boolean {
        val style = VerveThemePreferences.getStyle(activity)
        val dark = resolveIsDark(activity)
        val sdk = Build.VERSION.SDK_INT
        val activityName = activity.javaClass.simpleName

        synchronized(stateLock) {
            appliedStates[activity] = AppliedState(style = style, dark = dark)
        }

        if (style == AppThemeStyle.SYSTEM) {
            Log.i(
                TAG,
                "activity=$activityName style=${style.storageKey} dark=$dark api=$sdk outcome=fallback reason=style_system",
            )
            return false
        }

        if (sdk < Build.VERSION_CODES.R) {
            Log.i(
                TAG,
                "activity=$activityName style=${style.storageKey} dark=$dark api=$sdk outcome=fallback reason=sdk_below_30",
            )
            return false
        }

        val override = ColorResourcesOverride.getInstance()
        if (override == null) {
            Log.i(
                TAG,
                "activity=$activityName style=${style.storageKey} dark=$dark api=$sdk outcome=fallback reason=override_instance_null",
            )
            return false
        }

        val (primarySeed, tertiarySeed) = resolveWallpaperSeeds(activity)
        val scheme = buildVerveColorScheme(
            context = activity,
            seed = primarySeed,
            style = style,
            dark = dark,
            tertiarySeed = tertiarySeed,
            isIncognito = false,
        )
        val resourceMap = mapColorSchemeToPersonalizedResources(scheme, dark)
        val applied = override.applyIfPossible(activity, resourceMap)
        Log.i(
            TAG,
            "activity=$activityName style=${style.storageKey} dark=$dark api=$sdk " +
                "outcome=${if (applied) "applied" else "fallback"} " +
                "reason=${if (applied) "color_resources_override_ok" else "color_resources_override_rejected"}",
        )
        return applied
    }

    private fun ensureCollector(appContext: Context) {
        if (collectorStarted) return
        synchronized(stateLock) {
            if (collectorStarted) return
            collectorStarted = true
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        scope.launch {
            var first = true
            VerveThemePreferences.styleFlow(appContext).collect {
                if (first) {
                    first = false
                    return@collect
                }
                mainHandler.post {
                    for (listener in listeners) {
                        listener.onThemeChanged()
                    }
                }
            }
        }
    }

    private fun resolveIsDark(context: Context): Boolean {
        return when (NightModeUtils.getThemeSetting()) {
            ThemeType.LIGHT -> false
            ThemeType.DARK -> true
            else ->
                (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
        }
    }

    private fun resolveWallpaperSeeds(context: Context): Pair<Color?, Color?> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null to null
        val colors = runCatching {
            WallpaperManager.getInstance(context.applicationContext)
                .getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
        }.getOrNull() ?: return null to null
        val primary = Color(colors.primaryColor.toArgb())
        val secondary =
            Color((colors.secondaryColor ?: colors.tertiaryColor ?: colors.primaryColor).toArgb())
        return primary to secondary
    }

    private fun mapColorSchemeToPersonalizedResources(
        scheme: ColorScheme,
        dark: Boolean,
    ): Map<Int, Int> {
        val onSurfaceArgb = scheme.onSurface.toArgb()
        val inverseOnSurfaceArgb = scheme.inverseOnSurface.toArgb()
        val highlightAlpha = if (dark) 0x1F else 0x1A
        val disabledInverseAlpha = 0x61
        val secondaryInverseAlpha = 0xB3

        return mapOf(
            MaterialR.color.material_personalized_color_primary to scheme.primary.toArgb(),
            MaterialR.color.material_personalized_color_on_primary to scheme.onPrimary.toArgb(),
            MaterialR.color.material_personalized_color_primary_inverse to scheme.inversePrimary.toArgb(),
            MaterialR.color.material_personalized_color_primary_container to scheme.primaryContainer.toArgb(),
            MaterialR.color.material_personalized_color_on_primary_container to scheme.onPrimaryContainer.toArgb(),
            MaterialR.color.material_personalized_color_secondary to scheme.secondary.toArgb(),
            MaterialR.color.material_personalized_color_on_secondary to scheme.onSecondary.toArgb(),
            MaterialR.color.material_personalized_color_secondary_container to scheme.secondaryContainer.toArgb(),
            MaterialR.color.material_personalized_color_on_secondary_container to scheme.onSecondaryContainer.toArgb(),
            MaterialR.color.material_personalized_color_tertiary to scheme.tertiary.toArgb(),
            MaterialR.color.material_personalized_color_on_tertiary to scheme.onTertiary.toArgb(),
            MaterialR.color.material_personalized_color_tertiary_container to scheme.tertiaryContainer.toArgb(),
            MaterialR.color.material_personalized_color_on_tertiary_container to scheme.onTertiaryContainer.toArgb(),
            MaterialR.color.material_personalized_color_background to scheme.background.toArgb(),
            MaterialR.color.material_personalized_color_on_background to scheme.onBackground.toArgb(),
            MaterialR.color.material_personalized_color_surface to scheme.surface.toArgb(),
            MaterialR.color.material_personalized_color_on_surface to onSurfaceArgb,
            MaterialR.color.material_personalized_color_surface_variant to scheme.surfaceVariant.toArgb(),
            MaterialR.color.material_personalized_color_on_surface_variant to scheme.onSurfaceVariant.toArgb(),
            MaterialR.color.material_personalized_color_surface_inverse to scheme.inverseSurface.toArgb(),
            MaterialR.color.material_personalized_color_on_surface_inverse to inverseOnSurfaceArgb,
            MaterialR.color.material_personalized_color_surface_bright to scheme.surfaceBright.toArgb(),
            MaterialR.color.material_personalized_color_surface_dim to scheme.surfaceDim.toArgb(),
            MaterialR.color.material_personalized_color_surface_container to scheme.surfaceContainer.toArgb(),
            MaterialR.color.material_personalized_color_surface_container_low to scheme.surfaceContainerLow.toArgb(),
            MaterialR.color.material_personalized_color_surface_container_high to scheme.surfaceContainerHigh.toArgb(),
            MaterialR.color.material_personalized_color_surface_container_lowest to scheme.surfaceContainerLowest.toArgb(),
            MaterialR.color.material_personalized_color_surface_container_highest to scheme.surfaceContainerHighest.toArgb(),
            MaterialR.color.material_personalized_color_outline to scheme.outline.toArgb(),
            MaterialR.color.material_personalized_color_outline_variant to scheme.outlineVariant.toArgb(),
            MaterialR.color.material_personalized_color_error to scheme.error.toArgb(),
            MaterialR.color.material_personalized_color_on_error to scheme.onError.toArgb(),
            MaterialR.color.material_personalized_color_error_container to scheme.errorContainer.toArgb(),
            MaterialR.color.material_personalized_color_on_error_container to scheme.onErrorContainer.toArgb(),
            MaterialR.color.material_personalized_color_control_activated to scheme.primary.toArgb(),
            MaterialR.color.material_personalized_color_control_normal to scheme.onSurfaceVariant.toArgb(),
            MaterialR.color.material_personalized_color_control_highlight to
                ColorUtils.setAlphaComponent(onSurfaceArgb, highlightAlpha),
            MaterialR.color.material_personalized_color_text_primary_inverse to inverseOnSurfaceArgb,
            MaterialR.color.material_personalized_color_text_secondary_and_tertiary_inverse to
                ColorUtils.setAlphaComponent(inverseOnSurfaceArgb, secondaryInverseAlpha),
            MaterialR.color.material_personalized_color_text_secondary_and_tertiary_inverse_disabled to
                ColorUtils.setAlphaComponent(inverseOnSurfaceArgb, disabledInverseAlpha),
            MaterialR.color.material_personalized_color_text_primary_inverse_disable_only to
                ColorUtils.setAlphaComponent(inverseOnSurfaceArgb, disabledInverseAlpha),
            MaterialR.color.material_personalized_color_text_hint_foreground_inverse to
                ColorUtils.setAlphaComponent(inverseOnSurfaceArgb, disabledInverseAlpha),
        )
    }
}
