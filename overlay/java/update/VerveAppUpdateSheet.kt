package org.chromium.chrome.browser.verve.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VerveAppUpdateSheet(
    state: VerveAppUpdateUiState,
    onDismiss: () -> Unit,
    onCheckAgain: () -> Unit,
    onDownloadClick: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallClick: () -> Unit,
) {
    if (!state.isSheetVisible) return

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val manifest = state.availableUpdate
            val title = when (state.stage) {
                VerveUpdateStage.CHECKING -> "Checking for updates…"
                VerveUpdateStage.UP_TO_DATE -> "You're up to date"
                VerveUpdateStage.DOWNLOADING -> "Downloading Verve ${manifest?.versionName ?: ""}"
                VerveUpdateStage.VERIFYING -> "Verifying APK signature & SHA-256…"
                VerveUpdateStage.NEEDS_INSTALL_PERMISSION -> "Allow installing updates"
                VerveUpdateStage.READY_TO_INSTALL -> "Update ready to install"
                VerveUpdateStage.ERROR -> "Update failed"
                else -> "Verve ${manifest?.versionName ?: ""} is available"
            }

            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )

            val subtitle = when {
                manifest != null && manifest.apkSizeBytes > 0L ->
                    "Installed ${state.currentVersionName}  •  New ${manifest.versionName} (${formatBytes(manifest.apkSizeBytes)})"
                manifest != null ->
                    "Installed ${state.currentVersionName}  •  New ${manifest.versionName}"
                else ->
                    "Current version: ${state.currentVersionName}"
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            when (state.stage) {
                VerveUpdateStage.CHECKING,
                VerveUpdateStage.VERIFYING -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                VerveUpdateStage.DOWNLOADING -> {
                    val hasTotal = state.totalBytes > 0L
                    if (hasTotal) {
                        val fraction = (state.downloadedBytes.toFloat() / state.totalBytes.toFloat())
                            .coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        val percent = (fraction * 100f).toInt()
                        Text(
                            text = "${formatBytes(state.downloadedBytes)} / ${formatBytes(state.totalBytes)} ($percent%)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = "${formatBytes(state.downloadedBytes)} downloaded",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                VerveUpdateStage.NEEDS_INSTALL_PERMISSION -> {
                    Text(
                        text = "Turn on \"Allow from this source\" for Verve Browser in Android Settings, then come back to install the verified APK.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                VerveUpdateStage.ERROR -> {
                    Text(
                        text = state.errorMessage ?: "Something went wrong while updating.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                else -> Unit
            }

            val notes = manifest?.releaseNotes?.takeIf { it.isNotBlank() }
            if (notes != null && state.stage != VerveUpdateStage.UP_TO_DATE) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = notes,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (state.stage) {
                    VerveUpdateStage.DOWNLOADING -> {
                        OutlinedButton(onClick = onCancelDownload) {
                            Text("Cancel")
                        }
                    }

                    VerveUpdateStage.UPDATE_AVAILABLE -> {
                        TextButton(onClick = onDismiss) {
                            Text("Later")
                        }
                        Button(onClick = onDownloadClick) {
                            Text("Download & install")
                        }
                    }

                    VerveUpdateStage.NEEDS_INSTALL_PERMISSION -> {
                        TextButton(onClick = onDismiss) {
                            Text("Close")
                        }
                        Button(onClick = onInstallClick) {
                            Text("Open settings")
                        }
                    }

                    VerveUpdateStage.READY_TO_INSTALL -> {
                        TextButton(onClick = onDismiss) {
                            Text("Later")
                        }
                        Button(onClick = onInstallClick) {
                            Text("Install update")
                        }
                    }

                    VerveUpdateStage.ERROR -> {
                        TextButton(onClick = onDismiss) {
                            Text("Close")
                        }
                        Button(onClick = if (manifest != null) onDownloadClick else onCheckAgain) {
                            Text(if (manifest != null) "Retry download" else "Retry")
                        }
                    }

                    VerveUpdateStage.UP_TO_DATE -> {
                        TextButton(onClick = onCheckAgain) {
                            Text("Check again")
                        }
                        Button(onClick = onDismiss) {
                            Text("Done")
                        }
                    }

                    VerveUpdateStage.IDLE,
                    VerveUpdateStage.CHECKING,
                    VerveUpdateStage.VERIFYING -> {
                        TextButton(onClick = onDismiss) {
                            Text("Hide")
                        }
                    }
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}
