package org.chromium.chrome.browser.verve.ui.theme

import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.View
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.chromium.chrome.browser.night_mode.NightModeUtils
import org.chromium.components.browser_ui.styles.SemanticColorUtils
import org.chromium.chrome.browser.night_mode.R as NightModeR
import org.chromium.chrome.browser.night_mode.ThemeType
import org.chromium.chrome.browser.night_mode.settings.ThemeSettingsFragment

fun createThemeSettingsView(
    context: Context,
    delegate: ThemeSettingsFragment.DarkenWebsitesDelegate,
): View {
    return ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            VerveThemeSettingsScreen(delegate = delegate)
        }
    }
}

private class HorizontalHalfShape(private val leftHalf: Boolean) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val halfWidth = size.width / 2f
        val rect = if (leftHalf) {
            Rect(0f, 0f, halfWidth, size.height)
        } else {
            Rect(halfWidth, 0f, size.width, size.height)
        }
        return Outline.Rectangle(rect)
    }
}

@Composable
private fun VerveThemeSettingsScreen(
    delegate: ThemeSettingsFragment.DarkenWebsitesDelegate,
) {
    val context = LocalContext.current
    val themeStyle by VerveThemePreferences.styleFlow(context).collectAsState()
    val wallpaperSeeds = rememberWallpaperSeeds()
    val systemDark = isSystemInDarkTheme()

    var selectedTheme by remember { mutableIntStateOf(NightModeUtils.getThemeSetting()) }
    var darkenWebsites by remember { mutableStateOf(delegate.isChecked()) }

    val effectiveDark = when (selectedTheme) {
        ThemeType.LIGHT -> false
        ThemeType.DARK -> true
        else -> systemDark
    }

    val activeScheme = rememberVerveColorScheme(
        seed = wallpaperSeeds?.primary,
        style = themeStyle,
        dark = effectiveDark,
        tertiarySeed = wallpaperSeeds?.secondary,
    )

    val lightPreviewScheme = remember(context, wallpaperSeeds, themeStyle) {
        buildVerveColorScheme(
            context = context,
            seed = wallpaperSeeds?.primary,
            style = themeStyle,
            dark = false,
            tertiarySeed = wallpaperSeeds?.secondary,
        )
    }

    val darkPreviewScheme = remember(context, wallpaperSeeds, themeStyle) {
        buildVerveColorScheme(
            context = context,
            seed = wallpaperSeeds?.primary,
            style = themeStyle,
            dark = true,
            tertiarySeed = wallpaperSeeds?.secondary,
        )
    }

    val activityIsDark =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    val settingsColorContext = remember(context, effectiveDark, activityIsDark) {
        if (effectiveDark == activityIsDark) {
            context
        } else {
            val config = Configuration(context.resources.configuration).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    if (effectiveDark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            }
            ContextThemeWrapper(context.createConfigurationContext(config), context.theme)
        }
    }
    val settingsBgColor = remember(settingsColorContext) {
        Color(SemanticColorUtils.getSettingsBackgroundColor(settingsColorContext))
    }
    val settingsContainerColor = remember(settingsColorContext) {
        Color(SemanticColorUtils.getSettingsContainerBackgroundColor(settingsColorContext))
    }

    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    MaterialTheme(colorScheme = activeScheme) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = settingsBgColor,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = 12.dp,
                        bottom = 24.dp + navBottomPadding,
                    ),
            ) {
                // 1. System / Light / Dark preview cards
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ThemePreviewOption(
                        label = "System",
                        selected = selectedTheme == ThemeType.SYSTEM_DEFAULT,
                        onClick = {
                            selectedTheme = ThemeType.SYSTEM_DEFAULT
                            NightModeUtils.setThemeSetting(ThemeType.SYSTEM_DEFAULT)
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            PreviewCardMockup(
                                scheme = lightPreviewScheme,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(HorizontalHalfShape(leftHalf = true)),
                            )
                            PreviewCardMockup(
                                scheme = darkPreviewScheme,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(HorizontalHalfShape(leftHalf = false)),
                            )
                        }
                    }

                    ThemePreviewOption(
                        label = "Light",
                        selected = selectedTheme == ThemeType.LIGHT,
                        onClick = {
                            selectedTheme = ThemeType.LIGHT
                            NightModeUtils.setThemeSetting(ThemeType.LIGHT)
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        PreviewCardMockup(
                            scheme = lightPreviewScheme,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    ThemePreviewOption(
                        label = "Dark",
                        selected = selectedTheme == ThemeType.DARK,
                        onClick = {
                            selectedTheme = ThemeType.DARK
                            NightModeUtils.setThemeSetting(ThemeType.DARK)
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        PreviewCardMockup(
                            scheme = darkPreviewScheme,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // 2. Palette section label
                Text(
                    text = "Palette",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                )

                // 3. System palette radio row on surfaceContainer
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = settingsContainerColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .selectable(
                            selected = themeStyle == AppThemeStyle.SYSTEM,
                            role = Role.RadioButton,
                            onClick = {
                                VerveThemePreferences.setStyle(context, AppThemeStyle.SYSTEM)
                            },
                        ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = themeStyle == AppThemeStyle.SYSTEM,
                            onClick = null,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = AppThemeStyle.SYSTEM.title,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 4. Six style circles card on surfaceContainer (3 per row)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = settingsContainerColor,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        AppThemeStyle.circleStyles.chunked(3).forEach { rowStyles ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                            ) {
                                rowStyles.forEach { style ->
                                    val circleScheme = remember(context, wallpaperSeeds, style, effectiveDark) {
                                        buildVerveColorScheme(
                                            context = context,
                                            seed = wallpaperSeeds?.primary,
                                            style = style,
                                            dark = effectiveDark,
                                            tertiarySeed = wallpaperSeeds?.secondary,
                                        )
                                    }
                                    PaletteStyleCircleItem(
                                        title = style.title,
                                        primaryColor = circleScheme.primary,
                                        tertiaryColor = circleScheme.tertiary,
                                        selected = themeStyle == style,
                                        onClick = {
                                            VerveThemePreferences.setStyle(context, style)
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. Plain "Darken websites" switch at the bottom
                if (delegate.isVisible(selectedTheme)) {
                    Spacer(modifier = Modifier.height(16.dp))
                    val darkenTitle = remember(context) {
                        context.getString(NightModeR.string.darken_websites)
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = settingsContainerColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .toggleable(
                                value = darkenWebsites,
                                role = Role.Switch,
                                onValueChange = { enabled ->
                                    darkenWebsites = enabled
                                    delegate.onChanged(enabled)
                                },
                            ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = darkenTitle,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = darkenWebsites,
                                onCheckedChange = null,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemePreviewOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val cardShape = RoundedCornerShape(16.dp)
    val border = if (selected) {
        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    Column(
        modifier = modifier
            .clip(cardShape)
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = cardShape,
            border = border,
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp),
        ) {
            content()
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PreviewCardMockup(
    scheme: ColorScheme,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(scheme.surfaceContainerLow)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Subtle content placeholders
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(scheme.onSurfaceVariant.copy(alpha = 0.22f)),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.52f)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(scheme.onSurfaceVariant.copy(alpha = 0.16f)),
            )
        }

        // Bottom toolbar row: small tertiary square, wide primaryContainer pill, small tertiary square
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(scheme.tertiary),
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(16.dp)
                    .clip(CircleShape)
                    .background(scheme.primaryContainer),
            )
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(scheme.tertiary),
            )
        }
    }
}

@Composable
private fun PaletteStyleCircleItem(
    title: String,
    primaryColor: Color,
    tertiaryColor: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(vertical = 4.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(62.dp)
                .then(
                    if (selected) {
                        Modifier.border(
                            width = 2.5.dp,
                            color = MaterialTheme.colorScheme.primary,
                            shape = CircleShape,
                        )
                    } else {
                        Modifier
                    }
                )
                .padding(5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(primaryColor, tertiaryColor),
                        )
                    ),
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
