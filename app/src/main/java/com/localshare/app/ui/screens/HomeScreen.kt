package com.localshare.app.ui.screens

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
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.localshare.app.data.DeviceMode
import com.localshare.app.data.DeviceType
import com.localshare.app.ui.MainUiState
import com.localshare.app.ui.components.FocusableCard
import com.localshare.app.ui.components.FocusableOutlinedButton
import com.localshare.app.ui.components.StatusBadge

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    state: MainUiState,
    onClickReceive: () -> Unit,
    onClickSend: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenUpdateDialog: () -> Unit
) {
    val configuration = LocalConfiguration.current
    val sideBySide = state.isTv || configuration.screenWidthDp >= 600
    val receiveFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { receiveFocusRequester.requestFocus() }
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(
                horizontal = if (state.isTv) 44.dp else 20.dp,
                vertical = if (state.isTv) 28.dp else 20.dp
            ),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Minimal Material You Top Bar
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (state.deviceType == DeviceType.TV) Icons.Default.Tv else Icons.Default.Smartphone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            text = "Local Share",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = buildString {
                                append(state.deviceName)
                                if (state.localIp != null) {
                                    append("  •  ")
                                    append(state.localIp)
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (state.availableUpdate != null) {
                    Spacer(Modifier.width(10.dp))
                    FocusableOutlinedButton(
                        text = "Update v${state.availableUpdate.versionName}",
                        icon = Icons.Default.SystemUpdate,
                        tint = MaterialTheme.colorScheme.primary,
                        onClick = onOpenUpdateDialog
                    )
                }
            }

            // Live Wi-Fi Peer Presence Strip
            val wifiStatusLabel = when {
                state.readyReceivers.isNotEmpty() -> {
                    val names = state.readyReceivers.joinToString(", ") { it.name }
                    "Ready to receive: $names"
                }
                state.readySenders.isNotEmpty() -> {
                    val first = state.readySenders.first()
                    "${first.name} is waiting to send ${first.pendingItemName ?: "files"}"
                }
                state.peers.isNotEmpty() -> {
                    "${state.peers.size} device(s) open on Wi-Fi: ${state.peers.joinToString(", ") { it.name }}"
                }
                state.localIp != null -> "Connected to Wi-Fi • Looking for devices"
                else -> "Connect to Wi-Fi to find nearby devices"
            }

            val badgeBg = when {
                state.readyReceivers.isNotEmpty() -> MaterialTheme.colorScheme.primaryContainer
                state.readySenders.isNotEmpty() -> MaterialTheme.colorScheme.tertiaryContainer
                state.peers.isNotEmpty() -> MaterialTheme.colorScheme.secondaryContainer
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            }
            val badgeFg = when {
                state.readyReceivers.isNotEmpty() -> MaterialTheme.colorScheme.onPrimaryContainer
                state.readySenders.isNotEmpty() -> MaterialTheme.colorScheme.onTertiaryContainer
                state.peers.isNotEmpty() -> MaterialTheme.colorScheme.onSecondaryContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(badgeBg)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Icon(
                    Icons.Default.Wifi,
                    contentDescription = null,
                    tint = badgeFg,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = wifiStatusLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = badgeFg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.height(if (state.isTv) 28.dp else 24.dp))

        // Main Simple Two-Button Choice: Receive & Send
        if (sideBySide) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                BigActionTile(
                    title = "Receive",
                    subtitle = "Wait for another device on Wi-Fi to send files, folders, or APKs",
                    icon = Icons.Default.ArrowDownward,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    focusedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    badge = if (state.readySenders.isNotEmpty()) "${state.readySenders.size} waiting to send" else null,
                    onClick = onClickReceive,
                    modifier = Modifier
                        .weight(1f)
                        .height(if (state.isTv) 260.dp else 220.dp)
                        .focusRequester(receiveFocusRequester)
                )

                BigActionTile(
                    title = "Send",
                    subtitle = "Browse files and folders on this device and send to a receiver",
                    icon = Icons.Default.ArrowUpward,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    focusedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    badge = if (state.readyReceivers.isNotEmpty()) "${state.readyReceivers.size} ready to receive" else null,
                    onClick = onClickSend,
                    modifier = Modifier
                        .weight(1f)
                        .height(if (state.isTv) 260.dp else 220.dp)
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                BigActionTile(
                    title = "Receive",
                    subtitle = "Wait for another device on Wi-Fi to send files, folders, or APKs",
                    icon = Icons.Default.ArrowDownward,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    focusedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    badge = if (state.readySenders.isNotEmpty()) "${state.readySenders.size} waiting to send" else null,
                    onClick = onClickReceive,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(172.dp)
                        .focusRequester(receiveFocusRequester)
                )

                BigActionTile(
                    title = "Send",
                    subtitle = "Browse files and folders on this device and send to a receiver",
                    icon = Icons.Default.ArrowUpward,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    focusedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    badge = if (state.readyReceivers.isNotEmpty()) "${state.readyReceivers.size} ready to receive" else null,
                    onClick = onClickSend,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(172.dp)
                )
            }
        }

        Spacer(Modifier.height(if (state.isTv) 28.dp else 24.dp))

        // Compact Bottom Utility Bar (Files/Media Player & Settings)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FocusableOutlinedButton(
                text = "Files, Media & APKs",
                icon = Icons.Default.Folder,
                onClick = onOpenFiles
            )
            FocusableOutlinedButton(
                text = "Settings & Updates",
                icon = Icons.Default.Settings,
                onClick = onOpenSettings
            )
        }
    }
}

@Composable
private fun BigActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    containerColor: androidx.compose.ui.graphics.Color,
    focusedContainerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    badge: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FocusableCard(
        onClick = onClick,
        containerColor = containerColor,
        focusedContainerColor = focusedContainerColor,
        borderColor = contentColor.copy(alpha = 0.2f),
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        cornerRadius = 30.dp,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(contentColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(34.dp)
                    )
                }
                if (badge != null) {
                    StatusBadge(
                        label = badge,
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                    color = contentColor
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyLarge,
                    color = contentColor.copy(alpha = 0.82f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
