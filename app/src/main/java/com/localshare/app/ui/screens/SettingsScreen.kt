package com.localshare.app.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.localshare.app.BuildConfig
import com.localshare.app.network.NetworkUtils
import com.localshare.app.ui.MainUiState
import com.localshare.app.ui.components.FocusableButton
import com.localshare.app.ui.components.FocusableOutlinedButton
import com.localshare.app.ui.components.StatusBadge
import com.localshare.app.ui.theme.LocalShareColors

@Composable
fun SettingsScreen(
    state: MainUiState,
    receivedPath: String,
    onSaveDeviceName: (String) -> Unit,
    onToggleAutoAccept: (Boolean) -> Unit,
    onToggleAutoCheckUpdates: (Boolean) -> Unit,
    onRequestStoragePermission: () -> Unit,
    onRequestInstallPermission: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: () -> Unit
) {
    var nameInput by remember(state.deviceName) { mutableStateOf(state.deviceName) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            horizontal = if (state.isTv) 28.dp else 16.dp,
            vertical = if (state.isTv) 20.dp else 14.dp
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineMedium)
        }

        // Device Identity & Network Info
        item {
            SettingsCard(title = "Device & Network") {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("Device Name on Wi-Fi") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LocalShareColors.TealAccent,
                        unfocusedBorderColor = LocalShareColors.SurfaceBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "IP Address: ${state.localIp ?: "Not connected to Wi-Fi"}",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = "Discovery UDP ${NetworkUtils.DISCOVERY_PORT} • Transfer TCP ${NetworkUtils.TRANSFER_PORT}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "Received folder: $receivedPath",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    FocusableButton(
                        text = "Save Name",
                        icon = Icons.Default.Check,
                        onClick = { onSaveDeviceName(nameInput) }
                    )
                }
            }
        }

        // Transfer Preferences
        item {
            SettingsCard(title = "Transfer Behavior") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-Accept When Waiting to Receive",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Automatically accept incoming files and folders when Receive mode is active.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = state.autoAcceptInReceiveMode,
                        onCheckedChange = onToggleAutoAccept,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = LocalShareColors.Background,
                            checkedTrackColor = LocalShareColors.TealAccent
                        )
                    )
                }
            }
        }

        // Permissions Card
        item {
            SettingsCard(title = "Permissions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("All Files Storage Access", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Required to browse folders, videos, audio, and APKs anywhere on your phone or Google TV.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    if (state.hasAllFilesAccess) {
                        StatusBadge("Granted", LocalShareColors.Emerald)
                    } else {
                        FocusableButton(
                            text = "Grant",
                            icon = Icons.Default.Folder,
                            onClick = onRequestStoragePermission
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Install Received APKs & Updates", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Allows Local Share to install APKs sent from another device and apply GitHub auto-updates.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    if (state.canInstallApks) {
                        StatusBadge("Allowed", LocalShareColors.Emerald)
                    } else {
                        FocusableButton(
                            text = "Allow",
                            icon = Icons.Default.Android,
                            containerColor = LocalShareColors.Emerald,
                            onClick = onRequestInstallPermission
                        )
                    }
                }
            }
        }

        // GitHub Auto-Update Card
        item {
            SettingsCard(title = "GitHub Auto-Update") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Local Share v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Repository: github.com/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = LocalShareColors.SkyAccent
                        )
                        if (!state.updateStatusMessage.isNullOrBlank()) {
                            Text(
                                text = state.updateStatusMessage,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Check Automatically on Startup", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Checks GitHub Releases for newer APK versions whenever you open Local Share.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = state.autoCheckUpdates,
                        onCheckedChange = onToggleAutoCheckUpdates,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = LocalShareColors.Background,
                            checkedTrackColor = LocalShareColors.SkyAccent
                        )
                    )
                }

                if (state.isDownloadingUpdate) {
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { state.updateDownloadFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = LocalShareColors.SkyAccent,
                        trackColor = LocalShareColors.Background
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Downloading update: ${state.updateDownloadDetail}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = LocalShareColors.SkyAccent
                    )
                }

                Spacer(Modifier.height(14.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FocusableOutlinedButton(
                        text = if (state.isCheckingUpdates) "Checking..." else "Check for Updates",
                        icon = Icons.Default.Refresh,
                        enabled = !state.isCheckingUpdates && !state.isDownloadingUpdate,
                        onClick = onCheckForUpdates
                    )
                    if (state.availableUpdate != null) {
                        FocusableButton(
                            text = "Install v${state.availableUpdate.versionName}",
                            icon = Icons.Default.CloudDownload,
                            containerColor = LocalShareColors.SkyAccent,
                            enabled = !state.isDownloadingUpdate,
                            onClick = onDownloadUpdate
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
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
                .padding(16.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = LocalShareColors.TealAccent
            )
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}
