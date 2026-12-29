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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.localshare.app.data.DeviceMode
import com.localshare.app.data.DeviceType
import com.localshare.app.data.PeerDevice
import com.localshare.app.network.NetworkUtils
import com.localshare.app.ui.MainUiState
import com.localshare.app.ui.components.FocusableButton
import com.localshare.app.ui.components.FocusableCard
import com.localshare.app.ui.components.FocusableOutlinedButton
import com.localshare.app.ui.components.StatusBadge
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SendWaitingScreen(
    state: MainUiState,
    onBackToPicker: () -> Unit,
    onSendToPeer: (PeerDevice) -> Unit,
    onCancelTransfer: () -> Unit,
    onDone: () -> Unit,
    onConnectManualIp: () -> Unit
) {
    val firstReceiverFocus = remember { FocusRequester() }
    val transfer = state.activeTransfer
    val readyReceivers = state.readyReceivers
    val otherOpenPeers = state.peers.filter { it.mode != DeviceMode.WAITING_TO_RECEIVE }

    LaunchedEffect(readyReceivers.size, transfer?.isComplete, transfer?.errorMessage) {
        runCatching { firstReceiverFocus.requestFocus() }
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
                    onClick = onBackToPicker
                )
                Spacer(Modifier.width(14.dp))
                Text(
                    text = "Send to Device",
                    style = MaterialTheme.typography.headlineMedium
                )
            }
            state.stagedOffer?.let { offer ->
                StatusBadge(
                    label = "${offer.fileCount} file(s) • ${NetworkUtils.formatBytes(offer.totalBytes)}",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }

        // Staged Selection Summary
        state.stagedOffer?.let { offer ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Ready to send",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = offer.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = NetworkUtils.formatBytes(offer.totalBytes),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (transfer != null) {
            SendTransferProgressPanel(
                transfer = transfer,
                primaryFocusRequester = firstReceiverFocus,
                onCancel = onCancelTransfer,
                onSendMore = onBackToPicker,
                onDone = onDone
            )
        } else if (readyReceivers.isEmpty()) {
            // No device currently in Receive mode -> show clear "Waiting for receiver" state
            val infiniteTransition = rememberInfiniteTransition(label = "waitReceiverPulse")
            val pulseScale by infiniteTransition.animateFloat(
                initialValue = 0.94f,
                targetValue = 1.09f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1200),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "receiverPulseScale"
            )

            Surface(
                shape = RoundedCornerShape(30.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 34.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .scale(pulseScale)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.WifiFind,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(44.dp)
                        )
                    }

                    Text(
                        text = "Waiting for receiver...",
                        style = MaterialTheme.typography.headlineLarge,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Open Local Share on your Google TV or Android phone on the same Wi-Fi and press Receive. It will appear here automatically.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(4.dp))
                    FocusableOutlinedButton(
                        text = "Connect by IP",
                        icon = Icons.Default.Lan,
                        onClick = onConnectManualIp,
                        modifier = Modifier.focusRequester(firstReceiverFocus)
                    )
                }
            }

            // Optional secondary list of other open Local Share apps on Wi-Fi
            if (otherOpenPeers.isNotEmpty()) {
                Text(
                    text = "Other Open Devices on Wi-Fi",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    otherOpenPeers.forEach { peer ->
                        ReceiverPeerRow(
                            peer = peer,
                            isReadyReceiver = false,
                            onClick = { onSendToPeer(peer) }
                        )
                    }
                }
            }
        } else {
            // Ready receivers found!
            Text(
                text = "Ready to Receive (${readyReceivers.size})",
                style = MaterialTheme.typography.titleLarge
            )
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                readyReceivers.forEachIndexed { index, peer ->
                    ReceiverPeerRow(
                        peer = peer,
                        isReadyReceiver = true,
                        onClick = { onSendToPeer(peer) },
                        modifier = if (index == 0) Modifier.focusRequester(firstReceiverFocus) else Modifier
                    )
                }
            }

            if (otherOpenPeers.isNotEmpty()) {
                Text(
                    text = "Other Open Devices on Wi-Fi",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    otherOpenPeers.forEach { peer ->
                        ReceiverPeerRow(
                            peer = peer,
                            isReadyReceiver = false,
                            onClick = { onSendToPeer(peer) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceiverPeerRow(
    peer: PeerDevice,
    isReadyReceiver: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FocusableCard(
        onClick = onClick,
        containerColor = if (isReadyReceiver) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        focusedContainerColor = if (isReadyReceiver) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        modifier = modifier.fillMaxWidth()
    ) {
        val fg = if (isReadyReceiver) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        }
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
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(fg.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (peer.deviceType == DeviceType.TV) Icons.Default.Tv else Icons.Default.Smartphone,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        text = peer.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = fg
                    )
                    Text(
                        text = "${if (peer.deviceType == DeviceType.TV) "Google TV" else "Android"} • ${peer.ipAddress}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = fg.copy(alpha = 0.8f)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            StatusBadge(
                label = if (isReadyReceiver) "Send Now" else "App Open",
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                contentColor = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SendTransferProgressPanel(
    transfer: ActiveTransferState,
    primaryFocusRequester: FocusRequester,
    onCancel: () -> Unit,
    onSendMore: () -> Unit,
    onDone: () -> Unit
) {
    val inProgress = !transfer.isComplete && !transfer.isCancelled && transfer.errorMessage == null
    var confirmSecondsLeft by remember(transfer.transferId, transfer.awaitingConfirmation) {
        mutableIntStateOf(60)
    }

    LaunchedEffect(transfer.transferId, transfer.awaitingConfirmation) {
        while (transfer.awaitingConfirmation) {
            val elapsed = System.currentTimeMillis() - transfer.confirmationStartedAtMs
            confirmSecondsLeft = ((60_000L - elapsed) / 1000L).toInt().coerceIn(0, 60)
            delay(500L)
        }
    }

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
                                transfer.awaitingConfirmation -> MaterialTheme.colorScheme.tertiaryContainer
                                transfer.isComplete -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.secondaryContainer
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when {
                            transfer.errorMessage != null -> Icons.Default.ErrorOutline
                            transfer.awaitingConfirmation -> Icons.Default.HourglassTop
                            transfer.isComplete -> Icons.Default.CheckCircle
                            else -> Icons.AutoMirrored.Filled.Send
                        },
                        contentDescription = null,
                        tint = when {
                            transfer.errorMessage != null -> MaterialTheme.colorScheme.onErrorContainer
                            transfer.awaitingConfirmation -> MaterialTheme.colorScheme.onTertiaryContainer
                            transfer.isComplete -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.size(30.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            transfer.errorMessage != null -> "Send Failed"
                            transfer.isCancelled -> "Transfer Cancelled"
                            transfer.awaitingConfirmation -> "Waiting for ${transfer.peerName} to confirm..."
                            transfer.isComplete -> "Sent to ${transfer.peerName}"
                            else -> "Sending to ${transfer.peerName}"
                        },
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = when {
                            transfer.errorMessage != null -> transfer.errorMessage
                            transfer.awaitingConfirmation -> "Receiver has ${confirmSecondsLeft}s to confirm on their screen"
                            else -> transfer.currentFileName
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (transfer.awaitingConfirmation) {
                LinearProgressIndicator(
                    progress = { (confirmSecondsLeft / 60f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = MaterialTheme.colorScheme.tertiary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            } else if (inProgress || transfer.isComplete) {
                val percent = if (transfer.isComplete) 100 else (transfer.progressFraction * 100).toInt()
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
                        text = "Cancel",
                        icon = Icons.Default.Close,
                        tint = MaterialTheme.colorScheme.error,
                        onClick = onCancel,
                        modifier = Modifier.focusRequester(primaryFocusRequester)
                    )
                } else {
                    FocusableButton(
                        text = "Done",
                        icon = Icons.Default.CheckCircle,
                        onClick = onDone,
                        modifier = Modifier.focusRequester(primaryFocusRequester)
                    )
                    FocusableOutlinedButton(
                        text = "Send More",
                        icon = Icons.AutoMirrored.Filled.Send,
                        onClick = onSendMore
                    )
                }
            }
        }
    }
}
