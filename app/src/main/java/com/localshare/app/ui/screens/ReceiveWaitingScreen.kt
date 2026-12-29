package com.localshare.app.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.localshare.app.data.ActiveTransferState
import com.localshare.app.data.DeviceType
import com.localshare.app.data.FileKind
import com.localshare.app.data.PeerDevice
import com.localshare.app.network.NetworkUtils
import com.localshare.app.ui.MainUiState
import com.localshare.app.ui.components.FocusableButton
import com.localshare.app.ui.components.FocusableCard
import com.localshare.app.ui.components.FocusableOutlinedButton
import com.localshare.app.ui.components.StatusBadge
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReceiveWaitingScreen(
    state: MainUiState,
    onBack: () -> Unit,
    onPullFromPeer: (PeerDevice) -> Unit,
    onCancelTransfer: () -> Unit,
    onReceiveAnother: () -> Unit,
    onInstallApk: (File) -> Unit,
    onPlayVideo: (File) -> Unit,
    onPlayAudio: (File) -> Unit,
    onOpenReceivedFiles: () -> Unit,
    onConnectManualIp: () -> Unit
) {
    val primaryFocusRequester = remember { FocusRequester() }
    val transfer = state.activeTransfer

    LaunchedEffect(transfer?.isComplete, transfer?.errorMessage, transfer?.isCancelled) {
        runCatching { primaryFocusRequester.requestFocus() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = if (state.isTv) 44.dp else 20.dp,
                vertical = if (state.isTv) 28.dp else 18.dp
            ),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FocusableOutlinedButton(
                    text = "Back",
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    onClick = onBack
                )
                Spacer(Modifier.width(14.dp))
                Text(
                    text = "Receive",
                    style = MaterialTheme.typography.headlineMedium
                )
            }
            if (state.localIp != null) {
                StatusBadge(
                    label = state.localIp,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }

        // Main Body: Either Active/Finished Transfer Progress OR Waiting Window
        if (transfer != null) {
            ReceiveTransferProgressPanel(
                transfer = transfer,
                primaryFocusRequester = primaryFocusRequester,
                onCancel = onCancelTransfer,
                onReceiveAnother = onReceiveAnother,
                onInstallApk = onInstallApk,
                onPlayVideo = onPlayVideo,
                onPlayAudio = onPlayAudio,
                onOpenReceivedFiles = onOpenReceivedFiles
            )
        } else {
            // Waiting Window
            val infiniteTransition = rememberInfiniteTransition(label = "receivePulse")
            val pulseScale by infiniteTransition.animateFloat(
                initialValue = 0.94f,
                targetValue = 1.1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1200),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "pulseScale"
            )

            Surface(
                shape = RoundedCornerShape(30.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .scale(pulseScale)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.WifiTethering,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(48.dp)
                        )
                    }

                    Text(
                        text = "Waiting for sender...",
                        style = MaterialTheme.typography.headlineLarge,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Visible on Wi-Fi as \"${state.deviceName}\".\nWhen another device sends a file or folder, you will have 1 minute to confirm.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    if (state.localIp != null) {
                        StatusBadge(
                            label = "Ready to Receive • ${state.localIp}",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }

                    Spacer(Modifier.height(4.dp))
                    FocusableOutlinedButton(
                        text = "Connect by IP",
                        icon = Icons.Default.Lan,
                        onClick = onConnectManualIp,
                        modifier = Modifier.focusRequester(primaryFocusRequester)
                    )
                }
            }

            // If another device on Wi-Fi is already waiting to send, let user pull right away
            if (state.readySenders.isNotEmpty()) {
                Text(
                    text = "Devices Waiting to Send",
                    style = MaterialTheme.typography.titleLarge
                )
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    state.readySenders.forEach { peer ->
                        FocusableCard(
                            onClick = { onPullFromPeer(peer) },
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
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
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Spacer(Modifier.width(14.dp))
                                    Column {
                                        Text(
                                            text = peer.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer
                                        )
                                        Text(
                                            text = "${peer.pendingItemName ?: "Files"} • ${peer.pendingFileCount} file(s) • ${NetworkUtils.formatBytes(peer.pendingTotalBytes)}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                StatusBadge(
                                    label = "Receive Now",
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReceiveTransferProgressPanel(
    transfer: ActiveTransferState,
    primaryFocusRequester: FocusRequester,
    onCancel: () -> Unit,
    onReceiveAnother: () -> Unit,
    onInstallApk: (File) -> Unit,
    onPlayVideo: (File) -> Unit,
    onPlayAudio: (File) -> Unit,
    onOpenReceivedFiles: () -> Unit
) {
    val inProgress = !transfer.isComplete && !transfer.isCancelled && transfer.errorMessage == null
    val percent = if (transfer.isComplete) 100 else (transfer.progressFraction * 100).toInt()

    Surface(
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                transfer.errorMessage != null -> MaterialTheme.colorScheme.errorContainer
                                transfer.isComplete -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.secondaryContainer
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when {
                            transfer.errorMessage != null -> Icons.Default.ErrorOutline
                            transfer.isComplete -> Icons.Default.CheckCircle
                            else -> Icons.Default.Download
                        },
                        contentDescription = null,
                        tint = when {
                            transfer.errorMessage != null -> MaterialTheme.colorScheme.onErrorContainer
                            transfer.isComplete -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.size(30.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            transfer.errorMessage != null -> "Receive Failed"
                            transfer.isCancelled -> "Transfer Cancelled"
                            transfer.isComplete -> "Received from ${transfer.peerName}"
                            else -> "Receiving from ${transfer.peerName}"
                        },
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = transfer.errorMessage ?: transfer.currentFileName,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (inProgress || transfer.isComplete) {
                LinearProgressIndicator(
                    progress = { if (transfer.isComplete) 1f else transfer.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "$percent%  •  ${transfer.filesCompleted}/${transfer.totalFiles} file(s)  •  ${NetworkUtils.formatBytes(transfer.bytesTransferred)} / ${NetworkUtils.formatBytes(transfer.totalBytes)}",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = NetworkUtils.formatSpeed(transfer.bytesPerSecond),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (inProgress) {
                    FocusableOutlinedButton(
                        text = "Cancel Transfer",
                        icon = Icons.Default.Close,
                        tint = MaterialTheme.colorScheme.error,
                        onClick = onCancel,
                        modifier = Modifier.focusRequester(primaryFocusRequester)
                    )
                } else {
                    val apkFile = transfer.savedFiles.firstOrNull { NetworkUtils.classifyFile(it) == FileKind.APK }
                    val videoFile = transfer.savedFiles.firstOrNull { NetworkUtils.classifyFile(it) == FileKind.VIDEO }
                    val audioFile = transfer.savedFiles.firstOrNull { NetworkUtils.classifyFile(it) == FileKind.AUDIO }

                    if (apkFile != null) {
                        FocusableButton(
                            text = "Install ${apkFile.name}",
                            icon = Icons.Default.Android,
                            onClick = { onInstallApk(apkFile) },
                            modifier = Modifier.focusRequester(primaryFocusRequester)
                        )
                    }
                    if (videoFile != null) {
                        FocusableButton(
                            text = "Play Video",
                            icon = Icons.Default.PlayArrow,
                            onClick = { onPlayVideo(videoFile) },
                            modifier = if (apkFile == null) Modifier.focusRequester(primaryFocusRequester) else Modifier
                        )
                    }
                    if (audioFile != null) {
                        FocusableButton(
                            text = "Play Audio",
                            icon = Icons.Default.AudioFile,
                            onClick = { onPlayAudio(audioFile) },
                            modifier = if (apkFile == null && videoFile == null) {
                                Modifier.focusRequester(primaryFocusRequester)
                            } else Modifier
                        )
                    }
                    FocusableOutlinedButton(
                        text = "Receive Another",
                        icon = Icons.Default.Refresh,
                        onClick = onReceiveAnother,
                        modifier = if (apkFile == null && videoFile == null && audioFile == null) {
                            Modifier.focusRequester(primaryFocusRequester)
                        } else Modifier
                    )
                    if (transfer.isComplete) {
                        FocusableOutlinedButton(
                            text = "Open Received Folder",
                            icon = Icons.Default.Folder,
                            onClick = onOpenReceivedFiles
                        )
                    }
                }
            }
        }
    }
}
