package org.chromium.chrome.browser.verve.ui.theme

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppThemeStyle(
    val storageKey: String,
    val title: String,
) {
    SYSTEM(
        storageKey = "system",
        title = "System palette",
    ),
    TONAL_SPOT(
        storageKey = "tonal_spot",
        title = "Tonal",
    ),
    VIBRANT(
        storageKey = "vibrant",
        title = "Vibrant",
    ),
    EXPRESSIVE(
        storageKey = "expressive",
        title = "Expressive",
    ),
    NEUTRAL(
        storageKey = "neutral",
        title = "Neutral",
    ),
    CMF(
        storageKey = "cmf",
        title = "CMF",
    ),
    MONOCHROME(
        storageKey = "monochrome",
        title = "Monochrome",
    );

    companion object {
        val circleStyles: List<AppThemeStyle> = listOf(
            TONAL_SPOT,
            VIBRANT,
            EXPRESSIVE,
            NEUTRAL,
            CMF,
            MONOCHROME,
        )

        fun fromKey(key: String?): AppThemeStyle =
            entries.firstOrNull { it.storageKey == key } ?: SYSTEM
    }
}

object VerveThemePreferences {
    private const val PREFS_NAME = "verve_theme_prefs"
    private const val KEY_THEME_STYLE = "theme_style"

    private val lock = Any()

    @Volatile
    private var stateFlow: MutableStateFlow<AppThemeStyle>? = null

    fun styleFlow(context: Context): StateFlow<AppThemeStyle> =
        ensureFlow(context.applicationContext).asStateFlow()

    @JvmStatic
    fun getStyle(context: Context): AppThemeStyle =
        ensureFlow(context.applicationContext).value

    @JvmStatic
    fun setStyle(context: Context, style: AppThemeStyle) {
        val appContext = context.applicationContext
        val flow = ensureFlow(appContext)
        if (flow.value == style) return
        flow.value = style
        prefs(appContext).edit().putString(KEY_THEME_STYLE, style.storageKey).apply()
    }

    private fun ensureFlow(appContext: Context): MutableStateFlow<AppThemeStyle> {
        stateFlow?.let { return it }
        synchronized(lock) {
            stateFlow?.let { return it }
            val loaded = AppThemeStyle.fromKey(prefs(appContext).getString(KEY_THEME_STYLE, null))
            return MutableStateFlow(loaded).also { stateFlow = it }
        }
    }

    private fun prefs(appContext: Context): SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
