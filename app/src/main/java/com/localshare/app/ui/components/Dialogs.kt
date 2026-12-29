package com.localshare.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.localshare.app.data.ApkInfo
import com.localshare.app.data.IncomingTransferPrompt
import com.localshare.app.data.UpdateInfo
import com.localshare.app.network.NetworkUtils
import kotlinx.coroutines.delay
import java.io.File

@Composable
fun IncomingTransferDialog(
    prompt: IncomingTransferPrompt,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val acceptFocus = remember { FocusRequester() }
    val totalSeconds = (prompt.timeoutMs / 1000L).toInt().coerceAtLeast(1)
    var remainingSeconds by remember(prompt.transferId) { mutableIntStateOf(totalSeconds) }

    LaunchedEffect(prompt.transferId) {
        runCatching { acceptFocus.requestFocus() }
        while (remainingSeconds > 0) {
            val elapsed = System.currentTimeMillis() - prompt.createdAtMs
            val left = ((prompt.timeoutMs - elapsed) / 1000L).toInt().coerceIn(0, totalSeconds)
            remainingSeconds = left
            if (left <= 0) break
            delay(250L)
        }
    }

    AlertDialog(
        onDismissRequest = onDecline,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = "Confirm Incoming ${if (prompt.isFolder) "Folder" else "File"}",
                style = MaterialTheme.typography.headlineMedium
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${prompt.senderName} (${prompt.senderIp}) wants to send:",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = prompt.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "${prompt.fileCount} file(s) • ${NetworkUtils.formatBytes(prompt.totalBytes)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (prompt.containsApk) {
                    StatusBadge(
                        label = "Includes APK Installer",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { (remainingSeconds.toFloat() / totalSeconds.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerLowest
                )
                Text(
                    text = "Confirm within ${remainingSeconds}s",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        confirmButton = {
            FocusableButton(
                text = "Confirm Receive",
                icon = Icons.Default.Check,
                onClick = onAccept,
                modifier = Modifier.focusRequester(acceptFocus)
            )
        },
        dismissButton = {
            FocusableOutlinedButton(
                text = "Decline",
                icon = Icons.Default.Close,
                tint = MaterialTheme.colorScheme.error,
                onClick = onDecline
            )
        }
    )
}

@Composable
fun ManualIpDialog(
    onConnect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var ipText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Connect by IP Address", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "If your Wi-Fi router blocks automatic discovery, enter the IP shown on the other device:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = ipText,
                    onValueChange = { ipText = it },
                    placeholder = { Text("e.g. 192.168.1.42") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            FocusableButton(
                text = "Connect",
                icon = Icons.Default.Check,
                onClick = { onConnect(ipText) }
            )
        },
        dismissButton = {
            FocusableOutlinedButton(
                text = "Cancel",
                icon = Icons.Default.Close,
                onClick = onDismiss
            )
        }
    )
}

@Composable
fun ApkInspectorDialog(
    apkInfo: ApkInfo,
    onInstall: (File) -> Unit,
    onSend: (File) -> Unit,
    onDismiss: () -> Unit
) {
    val installFocus = remember { FocusRequester() }
    LaunchedEffect(apkInfo.file.absolutePath) {
        runCatching { installFocus.requestFocus() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Android,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(apkInfo.appName, style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("File: ${apkInfo.file.name}", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Package: ${apkInfo.packageName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Version: ${apkInfo.versionName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Size: ${NetworkUtils.formatBytes(apkInfo.sizeBytes)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            FocusableButton(
                text = "Install App",
                icon = Icons.Default.Android,
                onClick = { onInstall(apkInfo.file) },
                modifier = Modifier.focusRequester(installFocus)
            )
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FocusableOutlinedButton(
                    text = "Send",
                    icon = Icons.AutoMirrored.Filled.Send,
                    onClick = {
                        onDismiss()
                        onSend(apkInfo.file)
                    }
                )
                FocusableOutlinedButton(
                    text = "Close",
                    onClick = onDismiss
                )
            }
        }
    )
}

@Composable
fun GitHubUpdateDialog(
    update: UpdateInfo,
    isDownloading: Boolean,
    downloadFraction: Float,
    downloadDetail: String,
    onDownloadAndInstall: () -> Unit,
    onDismiss: () -> Unit
) {
    val downloadFocus = remember { FocusRequester() }
    LaunchedEffect(update.tagName) {
        runCatching { downloadFocus.requestFocus() }
    }

    AlertDialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text("Local Share v${update.versionName} Available", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Asset: ${update.apkAssetName} (${NetworkUtils.formatBytes(update.apkSizeBytes)})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = update.releaseNotes.take(600),
                    style = MaterialTheme.typography.bodyLarge
                )
                if (isDownloading) {
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { downloadFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    )
                    Text(
                        text = "Downloading: $downloadDetail",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {
            FocusableButton(
                text = if (isDownloading) "Downloading..." else "Download & Install",
                icon = Icons.Default.CloudDownload,
                enabled = !isDownloading,
                onClick = onDownloadAndInstall,
                modifier = Modifier.focusRequester(downloadFocus)
            )
        },
        dismissButton = {
            if (!isDownloading) {
                FocusableOutlinedButton(
                    text = "Later",
                    onClick = onDismiss
                )
            }
        }
    )
}
