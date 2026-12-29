package com.localshare.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.localshare.app.data.ActiveTransferState
import com.localshare.app.data.DeviceMode
import com.localshare.app.data.DeviceType
import com.localshare.app.data.FileKind
import com.localshare.app.data.PeerDevice
import com.localshare.app.data.PendingItemType
import com.localshare.app.data.StagedOffer
import com.localshare.app.data.TransferDirection
import com.localshare.app.network.NetworkUtils
import com.localshare.app.ui.MainUiState
import com.localshare.app.ui.components.FocusableButton
import com.localshare.app.ui.components.FocusableCard
import com.localshare.app.ui.components.FocusableOutlinedButton
import com.localshare.app.ui.components.StatusBadge
import com.localshare.app.ui.theme.LocalShareColors
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RadarScreen(
    state: MainUiState,
    onToggleReceiveMode: () -> Unit,
    onOpenFilesToSend: () -> Unit,
    onClearStagedOffer: () -> Unit,
    onSendStagedToPeer: (PeerDevice) -> Unit,
    onPickFilesForPeer: (PeerDevice) -> Unit,
    onPullFromPeer: (PeerDevice) -> Unit,
    onCancelTransfer: () -> Unit,
    onDismissTransfer: () -> Unit,
    onInstallApk: (File) -> Unit,
    onPlayVideo: (File) -> Unit,
    onPlayAudio: (File) -> Unit,
    onOpenReceivedFolder: () -> Unit,
    onConnectManualIp: () -> Unit,
    onOpenUpdateDialog: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            horizontal = if (state.isTv) 28.dp else 16.dp,
            vertical = if (state.isTv) 20.dp else 14.dp
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Update Banner (if GitHub has a newer release)
        if (state.availableUpdate != null) {
            item(key = "update_banner") {
                FocusableCard(
                    onClick = onOpenUpdateDialog,
                    containerColor = LocalShareColors.SkyAccent.copy(alpha = 0.14f),
                    borderColor = LocalShareColors.SkyAccent.copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Default.SystemUpdate,
                                contentDescription = null,
                                tint = LocalShareColors.SkyAccent,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Update v${state.availableUpdate.versionName} Available",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = LocalShareColors.TextPrimary
                                )
                                Text(
                                    text = "Tap or select to download and install from GitHub",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        StatusBadge("Update", LocalShareColors.SkyAccent)
                    }
                }
            }
        }

        // Local Device Header Card
        item(key = "this_device") {
            ThisDeviceStatusCard(state = state)
        }

        // Quick Mode Controls: Wait to Receive vs Stage File/Folder to Send
        item(key = "mode_controls") {
            val isReceiving = state.deviceMode == DeviceMode.WAITING_TO_RECEIVE
            val isSending = state.deviceMode == DeviceMode.WAITING_TO_SEND

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FocusableCard(
                    onClick = onToggleReceiveMode,
                    modifier = Modifier.weight(1f),
                    containerColor = if (isReceiving) {
                        LocalShareColors.Emerald.copy(alpha = 0.2f)
                    } else {
                        LocalShareColors.Surface
                    },
                    borderColor = if (isReceiving) LocalShareColors.Emerald else LocalShareColors.SurfaceBorder
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.ArrowDownward,
                                contentDescription = null,
                                tint = if (isReceiving) LocalShareColors.Emerald else LocalShareColors.TealAccent,
                                modifier = Modifier.size(26.dp)
                            )
                            if (isReceiving) {
                                StatusBadge("ACTIVE", LocalShareColors.Emerald)
                            }
                        }
                        Text(
                            text = if (isReceiving) "Waiting to Receive" else "Wait to Receive",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (isReceiving) {
                                "Other devices see you're ready to receive files & folders."
                            } else {
                                "Broadcast ready-to-receive status on Wi-Fi."
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                FocusableCard(
                    onClick = onOpenFilesToSend,
                    modifier = Modifier.weight(1f),
                    containerColor = if (isSending) {
                        LocalShareColors.Amber.copy(alpha = 0.18f)
                    } else {
                        LocalShareColors.Surface
                    },
                    borderColor = if (isSending) LocalShareColors.Amber else LocalShareColors.SurfaceBorder
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.ArrowUpward,
                                contentDescription = null,
                                tint = if (isSending) LocalShareColors.Amber else LocalShareColors.SkyAccent,
                                modifier = Modifier.size(26.dp)
                            )
                            if (isSending) {
                                StatusBadge("READY", LocalShareColors.Amber)
                            }
                        }
                        Text(
                            text = if (isSending) "Waiting to Send" else "Send File / Folder",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (isSending) {
                                "Pick another file/folder or select a peer below."
                            } else {
                                "Browse storage to send or stage a file, folder, or APK."
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        // Staged Offer Card (when this device is WAITING_TO_SEND)
        if (state.stagedOffer != null) {
            item(key = "staged_offer") {
                StagedOfferBanner(
                    offer = state.stagedOffer,
                    onClear = onClearStagedOffer
                )
            }
        }

        // Active / Just Finished Transfer Card
        if (state.activeTransfer != null) {
            item(key = "active_transfer") {
                ActiveTransferCard(
                    transfer = state.activeTransfer,
                    onCancel = onCancelTransfer,
                    onDismiss = onDismissTransfer,
                    onInstallApk = onInstallApk,
                    onPlayVideo = onPlayVideo,
                    onPlayAudio = onPlayAudio,
                    onOpenReceivedFolder = onOpenReceivedFolder
                )
            }
        }

        // Section Header: Nearby Open Devices on Same Wi-Fi
        item(key = "peers_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Devices on Same Wi-Fi (${state.peers.size})",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Shows open Local Share apps and whether they're waiting to send or receive",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Spacer(Modifier.width(8.dp))
                FocusableOutlinedButton(
                    text = "IP",
                    icon = Icons.Default.Lan,
                    onClick = onConnectManualIp
                )
            }
        }

        if (state.peers.isEmpty()) {
            item(key = "empty_peers") {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = LocalShareColors.Surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, LocalShareColors.SurfaceBorder, RoundedCornerShape(18.dp))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(LocalShareColors.TealAccent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Wifi,
                                contentDescription = null,
                                tint = LocalShareColors.TealAccent,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Text(
                            text = "Scanning Wi-Fi for Local Share...",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Open Local Share on your Google TV or Android phone on the same Wi-Fi network. It will appear here automatically in 1–2 seconds.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (state.localIp != null) {
                            Text(
                                text = "This device's IP: ${state.localIp}",
                                style = MaterialTheme.typography.labelLarge,
                                color = LocalShareColors.TealAccent
                            )
                        }
                    }
                }
            }
        } else {
            items(state.peers, key = { it.id }) { peer ->
                PeerDeviceCard(
                    peer = peer,
                    hasStagedOffer = state.stagedOffer != null,
                    stagedOfferName = state.stagedOffer?.displayName,
                    onSendStaged = { onSendStagedToPeer(peer) },
                    onPickAndSend = { onPickFilesForPeer(peer) },
                    onPullOffered = { onPullFromPeer(peer) }
                )
            }
        }

        // Recent Transfers Section
        if (state.recentTransfers.isNotEmpty()) {
            item(key = "recent_header") {
                Text(
                    text = "Recent Transfers",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            items(state.recentTransfers.take(5), key = { it.id }) { rec ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = LocalShareColors.Surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, LocalShareColors.SurfaceBorder, RoundedCornerShape(14.dp))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (rec.direction == TransferDirection.RECEIVING) {
                                        Icons.Default.Download
                                    } else {
                                        Icons.Default.Send
                                    },
                                    contentDescription = null,
                                    tint = if (rec.direction == TransferDirection.RECEIVING) {
                                        LocalShareColors.Emerald
                                    } else {
                                        LocalShareColors.SkyAccent
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = rec.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${if (rec.direction == TransferDirection.RECEIVING) "From" else "To"} ${rec.peerName} • ${rec.fileCount} file(s) • ${NetworkUtils.formatBytes(rec.totalBytes)}",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        }

                        if (rec.direction == TransferDirection.RECEIVING && rec.savedFiles.isNotEmpty()) {
                            val firstApk = rec.savedFiles.firstOrNull { NetworkUtils.classifyFile(it) == FileKind.APK }
                            val firstVideo = rec.savedFiles.firstOrNull { NetworkUtils.classifyFile(it) == FileKind.VIDEO }
                            val firstAudio = rec.savedFiles.firstOrNull { NetworkUtils.classifyFile(it) == FileKind.AUDIO }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (firstApk != null) {
                                    FocusableButton(
                                        text = "Install APK",
                                        icon = Icons.Default.Android,
                                        containerColor = LocalShareColors.Emerald,
                                        onClick = { onInstallApk(firstApk) }
                                    )
                                }
                                if (firstVideo != null) {
                                    FocusableButton(
                                        text = "Play Video",
                                        icon = Icons.Default.PlayArrow,
                                        containerColor = LocalShareColors.SkyAccent,
                                        onClick = { onPlayVideo(firstVideo) }
                                    )
                                }
                                if (firstAudio != null) {
                                    FocusableButton(
                                        text = "Play Audio",
                                        icon = Icons.Default.AudioFile,
                                        containerColor = LocalShareColors.Purple,
                                        onClick = { onPlayAudio(firstAudio) }
                                    )
                                }
                                FocusableOutlinedButton(
                                    text = "View Received",
                                    icon = Icons.Default.Folder,
                                    onClick = onOpenReceivedFolder
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThisDeviceStatusCard(state: MainUiState) {
    val (modeText, modeColor) = when (state.deviceMode) {
        DeviceMode.WAITING_TO_RECEIVE -> "Waiting to Receive" to LocalShareColors.Emerald
        DeviceMode.WAITING_TO_SEND -> "Waiting to Send" to LocalShareColors.Amber
        DeviceMode.TRANSFERRING -> "Transferring" to LocalShareColors.SkyAccent
        DeviceMode.IDLE -> "Online on Wi-Fi" to LocalShareColors.TealAccent
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = LocalShareColors.Surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, LocalShareColors.SurfaceBorder, RoundedCornerShape(18.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(LocalShareColors.TealAccent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (state.deviceType == DeviceType.TV) Icons.Default.Tv else Icons.Default.Smartphone,
                        contentDescription = null,
                        tint = LocalShareColors.TealAccent,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = state.deviceName,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (state.localIp != null) {
                            "Wi-Fi • ${state.localIp}"
                        } else {
                            "Connect to Wi-Fi to discover devices"
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            StatusBadge(label = modeText, color = modeColor)
        }
    }
}

@Composable
private fun StagedOfferBanner(
    offer: StagedOffer,
    onClear: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = LocalShareColors.Amber.copy(alpha = 0.14f)),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, LocalShareColors.Amber.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = when (offer.itemType) {
                        PendingItemType.FOLDER -> Icons.Default.Folder
                        PendingItemType.APK -> Icons.Default.Android
                        else -> Icons.Default.InsertDriveFile
                    },
                    contentDescription = null,
                    tint = LocalShareColors.Amber,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Ready to Send: ${offer.displayName}",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${offer.fileCount} file(s) • ${NetworkUtils.formatBytes(offer.totalBytes)} • Other devices can pull this now, or tap a device below to push.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            FocusableOutlinedButton(
                text = "Clear",
                icon = Icons.Default.Close,
                tint = LocalShareColors.Amber,
                onClick = onClear
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveTransferCard(
    transfer: ActiveTransferState,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    onInstallApk: (File) -> Unit,
    onPlayVideo: (File) -> Unit,
    onPlayAudio: (File) -> Unit,
    onOpenReceivedFolder: () -> Unit
) {
    val accent = when {
        transfer.errorMessage != null -> LocalShareColors.Coral
        transfer.isComplete -> LocalShareColors.Emerald
        transfer.isCancelled -> LocalShareColors.Amber
        else -> LocalShareColors.SkyAccent
    }
    val inProgress = !transfer.isComplete && !transfer.isCancelled && transfer.errorMessage == null

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = LocalShareColors.SurfaceElevated),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = when {
                            transfer.errorMessage != null -> Icons.Default.ErrorOutline
                            transfer.isComplete -> Icons.Default.CheckCircle
                            transfer.direction == TransferDirection.RECEIVING -> Icons.Default.Download
                            else -> Icons.Default.Send
                        },
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        val title = when {
                            transfer.errorMessage != null -> "Transfer Failed"
                            transfer.isCancelled -> "Transfer Cancelled"
                            transfer.isComplete -> if (transfer.direction == TransferDirection.RECEIVING) {
                                "Received from ${transfer.peerName}"
                            } else {
                                "Sent to ${transfer.peerName}"
                            }
                            transfer.direction == TransferDirection.RECEIVING -> "Receiving from ${transfer.peerName}"
                            else -> "Sending to ${transfer.peerName}"
                        }
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = transfer.errorMessage ?: transfer.currentFileName,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (inProgress) {
                    FocusableOutlinedButton(
                        text = "Cancel",
                        icon = Icons.Default.Close,
                        tint = LocalShareColors.Coral,
                        onClick = onCancel
                    )
                } else {
                    FocusableOutlinedButton(
                        text = "Dismiss",
                        icon = Icons.Default.Close,
                        onClick = onDismiss
                    )
                }
            }

            if (inProgress || transfer.isComplete) {
                LinearProgressIndicator(
                    progress = { if (transfer.isComplete) 1f else transfer.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = accent,
                    trackColor = LocalShareColors.Surface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${transfer.filesCompleted}/${transfer.totalFiles} file(s) • ${NetworkUtils.formatBytes(transfer.bytesTransferred)} / ${NetworkUtils.formatBytes(transfer.totalBytes)}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = NetworkUtils.formatSpeed(transfer.bytesPerSecond),
                        style = MaterialTheme.typography.labelLarge,
                        color = accent
                    )
                }
            }

            // Quick post-receive actions (Install APK, Play Video, Play Audio, View Folder)
            if (transfer.isComplete && transfer.direction == TransferDirection.RECEIVING && transfer.savedFiles.isNotEmpty()) {
                val apkFile = transfer.savedFiles.firstOrNull { NetworkUtils.classifyFile(it) == FileKind.APK }
                val videoFile = transfer.savedFiles.firstOrNull { NetworkUtils.classifyFile(it) == FileKind.VIDEO }
                val audioFile = transfer.savedFiles.firstOrNull { NetworkUtils.classifyFile(it) == FileKind.AUDIO }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (apkFile != null) {
                        FocusableButton(
                            text = "Install ${apkFile.name}",
                            icon = Icons.Default.Android,
                            containerColor = LocalShareColors.Emerald,
                            onClick = { onInstallApk(apkFile) }
                        )
                    }
                    if (videoFile != null) {
                        FocusableButton(
                            text = "Play Video",
                            icon = Icons.Default.PlayArrow,
                            containerColor = LocalShareColors.SkyAccent,
                            onClick = { onPlayVideo(videoFile) }
                        )
                    }
                    if (audioFile != null) {
                        FocusableButton(
                            text = "Play Audio",
                            icon = Icons.Default.AudioFile,
                            containerColor = LocalShareColors.Purple,
                            onClick = { onPlayAudio(audioFile) }
                        )
                    }
                    FocusableOutlinedButton(
                        text = "Open Received Folder",
                        icon = Icons.Default.Folder,
                        onClick = onOpenReceivedFolder
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeerDeviceCard(
    peer: PeerDevice,
    hasStagedOffer: Boolean,
    stagedOfferName: String?,
    onSendStaged: () -> Unit,
    onPickAndSend: () -> Unit,
    onPullOffered: () -> Unit
) {
    val (statusLabel, statusColor) = when (peer.mode) {
        DeviceMode.WAITING_TO_RECEIVE -> "Waiting to Receive" to LocalShareColors.Emerald
        DeviceMode.WAITING_TO_SEND -> {
            val kindText = when (peer.pendingItemType) {
                PendingItemType.FOLDER -> "Folder"
                PendingItemType.APK -> "APK"
                PendingItemType.MULTIPLE -> "${peer.pendingFileCount} files"
                else -> "File"
            }
            "Waiting to Send $kindText" to LocalShareColors.Amber
        }
        DeviceMode.TRANSFERRING -> "Transferring..." to LocalShareColors.SkyAccent
        DeviceMode.IDLE -> "App Open" to LocalShareColors.TealAccent
    }

    val defaultCardAction: () -> Unit = when {
        peer.mode == DeviceMode.WAITING_TO_SEND -> onPullOffered
        hasStagedOffer -> onSendStaged
        else -> onPickAndSend
    }

    FocusableCard(
        onClick = defaultCardAction,
        borderColor = when (peer.mode) {
            DeviceMode.WAITING_TO_RECEIVE -> LocalShareColors.Emerald.copy(alpha = 0.6f)
            DeviceMode.WAITING_TO_SEND -> LocalShareColors.Amber.copy(alpha = 0.65f)
            else -> LocalShareColors.SurfaceBorder
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(statusColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (peer.deviceType == DeviceType.TV) Icons.Default.Tv else Icons.Default.Smartphone,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = peer.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${if (peer.deviceType == DeviceType.TV) "Google TV" else "Android"} • ${peer.ipAddress} • v${peer.appVersion}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                StatusBadge(label = statusLabel, color = statusColor)
            }

            if (peer.mode == DeviceMode.WAITING_TO_SEND && !peer.pendingItemName.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(LocalShareColors.Amber.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = when (peer.pendingItemType) {
                            PendingItemType.FOLDER -> Icons.Default.Folder
                            PendingItemType.APK -> Icons.Default.Android
                            else -> Icons.Default.InsertDriveFile
                        },
                        contentDescription = null,
                        tint = LocalShareColors.Amber,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${peer.pendingItemName} (${peer.pendingFileCount} file(s), ${NetworkUtils.formatBytes(peer.pendingTotalBytes)})",
                        style = MaterialTheme.typography.bodyLarge,
                        color = LocalShareColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (peer.mode == DeviceMode.WAITING_TO_SEND) {
                    FocusableButton(
                        text = "Receive Now",
                        icon = Icons.Default.Download,
                        containerColor = LocalShareColors.Amber,
                        contentColor = Color(0xFF3B1902),
                        onClick = onPullOffered
                    )
                }
                if (hasStagedOffer) {
                    FocusableButton(
                        text = "Send \"${stagedOfferName?.take(20) ?: "Staged"}\"",
                        icon = Icons.Default.Send,
                        containerColor = if (peer.mode == DeviceMode.WAITING_TO_RECEIVE) {
                            LocalShareColors.Emerald
                        } else {
                            LocalShareColors.TealAccent
                        },
                        onClick = onSendStaged
                    )
                }
                FocusableOutlinedButton(
                    text = if (hasStagedOffer) "Pick Other Files" else "Send File / Folder",
                    icon = Icons.Default.Folder,
                    onClick = onPickAndSend
                )
            }
        }
    }
}
