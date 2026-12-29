package com.localshare.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.localshare.app.data.ApkInfo
import com.localshare.app.data.DeviceMode
import com.localshare.app.data.DeviceType
import com.localshare.app.data.IncomingTransferPrompt
import com.localshare.app.data.PeerDevice
import com.localshare.app.data.StagedOffer
import com.localshare.app.data.UpdateInfo
import com.localshare.app.network.NetworkUtils
import com.localshare.app.ui.theme.LocalShareColors
import java.io.File

@Composable
fun IncomingTransferDialog(
    prompt: IncomingTransferPrompt,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDecline,
        containerColor = LocalShareColors.SurfaceElevated,
        title = {
            Text(
                text = "Incoming ${if (prompt.isFolder) "Folder" else "File"} Transfer",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${prompt.senderName} (${prompt.senderIp}) wants to send:",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = prompt.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = LocalShareColors.TealAccent
                )
                Text(
                    text = "${prompt.fileCount} file(s) • ${NetworkUtils.formatBytes(prompt.totalBytes)}",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (prompt.containsApk) {
                    StatusBadge("Includes APK Installer", LocalShareColors.Emerald)
                }
            }
        },
        confirmButton = {
            FocusableButton(
                text = "Accept",
                icon = Icons.Default.Check,
                containerColor = LocalShareColors.Emerald,
                onClick = onAccept
            )
        },
        dismissButton = {
            FocusableOutlinedButton(
                text = "Decline",
                icon = Icons.Default.Close,
                tint = LocalShareColors.Coral,
                onClick = onDecline
            )
        }
    )
}

@Composable
fun SelectTargetDeviceDialog(
    offer: StagedOffer,
    peers: List<PeerDevice>,
    onSelectPeer: (PeerDevice) -> Unit,
    onStageInstead: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LocalShareColors.SurfaceElevated,
        title = {
            Text("Send ${offer.displayName}", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${offer.fileCount} file(s) • ${NetworkUtils.formatBytes(offer.totalBytes)}",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (peers.isEmpty()) {
                    Text(
                        text = "No other Local Share apps detected on Wi-Fi right now. You can stage this transfer as 'Waiting to Send' so your other device can pull it as soon as you open the app.",
                        style = MaterialTheme.typography.bodyLarge
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(peers, key = { it.id }) { peer ->
                            val badge = when (peer.mode) {
                                DeviceMode.WAITING_TO_RECEIVE -> "Waiting to Receive" to LocalShareColors.Emerald
                                DeviceMode.WAITING_TO_SEND -> "Waiting to Send" to LocalShareColors.Amber
                                DeviceMode.TRANSFERRING -> "Busy" to LocalShareColors.SkyAccent
                                DeviceMode.IDLE -> "Online" to LocalShareColors.TealAccent
                            }
                            FocusableCard(
                                onClick = { onSelectPeer(peer) },
                                containerColor = LocalShareColors.Surface
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = if (peer.deviceType == DeviceType.TV) Icons.Default.Tv else Icons.Default.Smartphone,
                                            contentDescription = null,
                                            tint = badge.second,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column {
                                            Text(peer.name, style = MaterialTheme.typography.titleMedium)
                                            Text(peer.ipAddress, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                    StatusBadge(badge.first, badge.second)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            FocusableButton(
                text = "Wait to Send",
                icon = Icons.Default.WifiTethering,
                containerColor = LocalShareColors.Amber,
                contentColor = Color(0xFF3B1902),
                onClick = onStageInstead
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
fun ManualIpDialog(
    onConnect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var ipText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LocalShareColors.SurfaceElevated,
        title = { Text("Connect by IP Address", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "If your Wi-Fi router blocks automatic discovery, enter the IP shown on your Google TV or phone:",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = ipText,
                    onValueChange = { ipText = it },
                    placeholder = { Text("e.g. 192.168.1.42") },
                    singleLine = true,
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
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LocalShareColors.SurfaceElevated,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Android,
                    contentDescription = null,
                    tint = LocalShareColors.Emerald,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(apkInfo.appName, style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("File: ${apkInfo.file.name}", style = MaterialTheme.typography.bodyLarge)
                Text("Package: ${apkInfo.packageName}", style = MaterialTheme.typography.bodyMedium)
                Text("Version: ${apkInfo.versionName}", style = MaterialTheme.typography.bodyMedium)
                Text("Size: ${NetworkUtils.formatBytes(apkInfo.sizeBytes)}", style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {
            FocusableButton(
                text = "Install App",
                icon = Icons.Default.Android,
                containerColor = LocalShareColors.Emerald,
                onClick = { onInstall(apkInfo.file) }
            )
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FocusableOutlinedButton(
                    text = "Send",
                    icon = Icons.Default.Send,
                    tint = LocalShareColors.TealAccent,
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
    AlertDialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        containerColor = LocalShareColors.SurfaceElevated,
        title = {
            Text("Local Share v${update.versionName} Available", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Asset: ${update.apkAssetName} (${NetworkUtils.formatBytes(update.apkSizeBytes)})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalShareColors.SkyAccent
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
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = LocalShareColors.SkyAccent,
                        trackColor = LocalShareColors.Background
                    )
                    Text(
                        text = "Downloading: $downloadDetail",
                        style = MaterialTheme.typography.bodyMedium,
                        color = LocalShareColors.SkyAccent
                    )
                }
            }
        },
        confirmButton = {
            FocusableButton(
                text = if (isDownloading) "Downloading..." else "Download & Install",
                icon = Icons.Default.CloudDownload,
                containerColor = LocalShareColors.SkyAccent,
                enabled = !isDownloading,
                onClick = onDownloadAndInstall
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
