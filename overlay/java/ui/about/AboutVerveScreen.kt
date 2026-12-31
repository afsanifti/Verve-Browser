package org.chromium.chrome.browser.verve.ui.about

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale
import org.chromium.chrome.browser.verve.update.VerveAppUpdateUiState
import org.chromium.chrome.browser.verve.update.VerveUpdateStage
import org.chromium.components.browser_ui.styles.SemanticColorUtils

private data class AboutInfoRow(
    val title: String,
    val subtitle: String,
    val onClick: (() -> Unit)? = null,
)

@Composable
fun AboutVerveScreen(
    appVersion: String,
    chromiumVersion: String,
    osVersion: String,
    legalInfo: String,
    bundledReleaseNotes: String,
    updateState: VerveAppUpdateUiState,
    onLegalClick: (() -> Unit)?,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallUpdate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = remember(appVersion, chromiumVersion, osVersion, legalInfo, onLegalClick) {
        listOf(
            AboutInfoRow(title = "Application version", subtitle = appVersion),
            AboutInfoRow(title = "Chromium version", subtitle = chromiumVersion),
            AboutInfoRow(title = "Operating system", subtitle = osVersion),
            AboutInfoRow(title = "Legal information", subtitle = legalInfo, onClick = onLegalClick),
        )
    }

    val availableManifest = updateState.availableUpdate
    val showingUpdateNotes = !availableManifest?.releaseNotes.isNullOrBlank()
    val notesTitle = if (showingUpdateNotes) {
        "Release notes (${availableManifest!!.versionName})"
    } else {
        "Release notes ($appVersion)"
    }
    val notesMarkdown = when {
        showingUpdateNotes -> availableManifest!!.releaseNotes
        bundledReleaseNotes.isNotBlank() -> bundledReleaseNotes
        !updateState.latestReleaseNotes.isNullOrBlank() -> updateState.latestReleaseNotes
        else -> "No release notes included in this build."
    }

    val context = LocalContext.current
    val settingsBgColor = remember(context) {
        Color(SemanticColorUtils.getSettingsBackgroundColor(context))
    }
    val settingsContainerColor = remember(context) {
        Color(SemanticColorUtils.getSettingsContainerBackgroundColor(context))
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(settingsBgColor),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Segmented info group matching About Chrome's layout
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                rows.forEachIndexed { index, row ->
                    val shape = segmentedItemShape(index = index, totalCount = rows.size)
                    Surface(
                        shape = shape,
                        color = settingsContainerColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .then(
                                if (row.onClick != null) {
                                    Modifier.clickable(
                                        role = Role.Button,
                                        onClick = row.onClick,
                                    )
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = row.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = row.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Separate container for release_notes.txt Markdown
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = settingsContainerColor,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = notesTitle,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    VerveMarkdownText(markdown = notesMarkdown)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }

        StickyUpdateBar(
            state = updateState,
            containerColor = settingsBgColor,
            onCheckForUpdates = onCheckForUpdates,
            onDownloadUpdate = onDownloadUpdate,
            onCancelDownload = onCancelDownload,
            onInstallUpdate = onInstallUpdate,
        )
    }
}

@Composable
private fun StickyUpdateBar(
    state: VerveAppUpdateUiState,
    containerColor: Color,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallUpdate: () -> Unit,
) {
    val manifest = state.availableUpdate
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val buttonRadius by animateDpAsState(
        targetValue = if (isPressed) 16.dp else 28.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "stickyUpdateButtonRadius",
    )
    val buttonShape = RoundedCornerShape(buttonRadius)

    val statusText: String? = when (state.stage) {
        VerveUpdateStage.CHECKING -> "Checking for updates..."
        VerveUpdateStage.UP_TO_DATE -> "You're up to date"
        VerveUpdateStage.UPDATE_AVAILABLE -> {
            val sizeLabel = manifest?.apkSizeBytes?.takeIf { it > 0L }?.let {
                " (${formatBytes(it)})"
            }.orEmpty()
            "Verve ${manifest?.versionName.orEmpty()} is available$sizeLabel"
        }
        VerveUpdateStage.DOWNLOADING -> {
            if (state.totalBytes > 0L) {
                val pct = ((state.downloadedBytes * 100L) / state.totalBytes).coerceIn(0L, 100L)
                "Downloading ${formatBytes(state.downloadedBytes)} / ${formatBytes(state.totalBytes)} ($pct%)"
            } else {
                "Downloading ${formatBytes(state.downloadedBytes)}"
            }
        }
        VerveUpdateStage.VERIFYING -> "Verifying APK signature & SHA-256..."
        VerveUpdateStage.NEEDS_INSTALL_PERMISSION ->
            "Allow installing from this source to finish installing."
        VerveUpdateStage.READY_TO_INSTALL -> "Update verified and ready to install."
        VerveUpdateStage.ERROR -> state.errorMessage ?: "Update failed."
        VerveUpdateStage.IDLE -> null
    }

    val isError = state.stage == VerveUpdateStage.ERROR
    val showProgress = state.stage == VerveUpdateStage.CHECKING ||
        state.stage == VerveUpdateStage.DOWNLOADING ||
        state.stage == VerveUpdateStage.VERIFYING

    Surface(
        color = containerColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AnimatedVisibility(
                visible = statusText != null || showProgress,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (statusText != null) {
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isError) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    if (state.stage == VerveUpdateStage.DOWNLOADING && state.totalBytes > 0L) {
                        val fraction = (state.downloadedBytes.toFloat() / state.totalBytes.toFloat())
                            .coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else if (showProgress) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            when (state.stage) {
                VerveUpdateStage.DOWNLOADING -> {
                    OutlinedButton(
                        onClick = onCancelDownload,
                        shape = buttonShape,
                        interactionSource = interactionSource,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp),
                    ) {
                        Text("Cancel download")
                    }
                }

                VerveUpdateStage.UPDATE_AVAILABLE -> {
                    Button(
                        onClick = onDownloadUpdate,
                        shape = buttonShape,
                        interactionSource = interactionSource,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp),
                    ) {
                        Text("Download Update")
                    }
                }

                VerveUpdateStage.READY_TO_INSTALL -> {
                    Button(
                        onClick = onInstallUpdate,
                        shape = buttonShape,
                        interactionSource = interactionSource,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp),
                    ) {
                        Text("Install Update")
                    }
                }

                VerveUpdateStage.NEEDS_INSTALL_PERMISSION -> {
                    Button(
                        onClick = onInstallUpdate,
                        shape = buttonShape,
                        interactionSource = interactionSource,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp),
                    ) {
                        Text("Allow & Install Update")
                    }
                }

                VerveUpdateStage.CHECKING,
                VerveUpdateStage.VERIFYING -> {
                    Button(
                        onClick = {},
                        enabled = false,
                        shape = buttonShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                            Text(
                                if (state.stage == VerveUpdateStage.CHECKING) {
                                    "Checking for updates..."
                                } else {
                                    "Verifying update..."
                                },
                            )
                        }
                    }
                }

                VerveUpdateStage.ERROR -> {
                    if (manifest != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = onCheckForUpdates,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("Recheck")
                            }
                            Button(
                                onClick = onDownloadUpdate,
                                shape = buttonShape,
                                interactionSource = interactionSource,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 56.dp),
                            ) {
                                Text("Download Update")
                            }
                        }
                    } else {
                        Button(
                            onClick = onCheckForUpdates,
                            shape = buttonShape,
                            interactionSource = interactionSource,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp),
                        ) {
                            Text("Check for updates")
                        }
                    }
                }

                VerveUpdateStage.IDLE,
                VerveUpdateStage.UP_TO_DATE -> {
                    Button(
                        onClick = onCheckForUpdates,
                        shape = buttonShape,
                        interactionSource = interactionSource,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp),
                    ) {
                        Text("Check for updates")
                    }
                }
            }
        }
    }
}

private fun segmentedItemShape(index: Int, totalCount: Int): RoundedCornerShape {
    val outer = 22.dp
    val inner = 4.dp
    return when {
        totalCount <= 1 -> RoundedCornerShape(outer)
        index == 0 -> RoundedCornerShape(
            topStart = outer,
            topEnd = outer,
            bottomStart = inner,
            bottomEnd = inner,
        )
        index == totalCount - 1 -> RoundedCornerShape(
            topStart = inner,
            topEnd = inner,
            bottomStart = outer,
            bottomEnd = outer,
        )
        else -> RoundedCornerShape(inner)
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}