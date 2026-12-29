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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.localshare.app.data.FileItem
import com.localshare.app.data.FileKind
import com.localshare.app.data.QuickFolder
import com.localshare.app.network.NetworkUtils
import com.localshare.app.ui.MainUiState
import com.localshare.app.ui.components.FocusableButton
import com.localshare.app.ui.components.FocusableCard
import com.localshare.app.ui.components.FocusableChip
import com.localshare.app.ui.components.FocusableOutlinedButton
import com.localshare.app.ui.theme.LocalShareColors
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilesScreen(
    state: MainUiState,
    onSelectQuickFolder: (QuickFolder) -> Unit,
    onNavigateUp: () -> Unit,
    onRefresh: () -> Unit,
    onSearchChange: (String) -> Unit,
    onOpenItem: (FileItem) -> Unit,
    onToggleSelect: (FileItem) -> Unit,
    onSendFilesNow: (List<File>) -> Unit,
    onStageFilesToSend: (List<File>) -> Unit,
    onDeleteSelected: () -> Unit,
    onClearSelection: () -> Unit,
    onRequestStoragePermission: () -> Unit,
    onOpenSystemPicker: () -> Unit
) {
    val filteredFiles = remember(state.files, state.searchQuery) {
        val q = state.searchQuery.trim()
        if (q.isEmpty()) state.files
        else state.files.filter { it.name.contains(q, ignoreCase = true) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                horizontal = if (state.isTv) 28.dp else 16.dp,
                vertical = if (state.isTv) 16.dp else 12.dp
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Storage Permission Banner when full storage access is not yet granted
        if (!state.hasAllFilesAccess) {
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Storage Permission Needed",
                            style = MaterialTheme.typography.titleMedium,
                            color = LocalShareColors.Amber
                        )
                        Text(
                            text = "Grant All Files Access so Local Share can browse folders, videos, audio, and APKs across your device.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    FocusableButton(
                        text = "Grant Access",
                        icon = Icons.Default.LockOpen,
                        containerColor = LocalShareColors.Amber,
                        contentColor = Color(0xFF3B1902),
                        onClick = onRequestStoragePermission
                    )
                }
            }
        }

        // Quick Category Bar
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(QuickFolder.entries) { folder ->
                val icon = when (folder) {
                    QuickFolder.RECEIVED -> Icons.Default.Download
                    QuickFolder.INTERNAL -> Icons.Default.Storage
                    QuickFolder.DOWNLOADS -> Icons.Default.Folder
                    QuickFolder.VIDEOS -> Icons.Default.VideoFile
                    QuickFolder.AUDIO -> Icons.Default.AudioFile
                    QuickFolder.APKS -> Icons.Default.Android
                }
                FocusableChip(
                    label = folder.label,
                    icon = icon,
                    selected = state.activeQuickFolder == folder &&
                        (state.isCategoryScanMode || folder in setOf(QuickFolder.RECEIVED, QuickFolder.INTERNAL, QuickFolder.DOWNLOADS)),
                    onClick = { onSelectQuickFolder(folder) }
                )
            }
        }

        // Navigation / Action Toolbar
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!state.isCategoryScanMode) {
                FocusableOutlinedButton(
                    text = "Up",
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    onClick = onNavigateUp
                )
            }
            FocusableOutlinedButton(
                text = "Refresh",
                icon = Icons.Default.Refresh,
                onClick = onRefresh
            )
            if (!state.isCategoryScanMode && state.currentDirectory != null) {
                FocusableOutlinedButton(
                    text = "Send This Folder",
                    icon = Icons.Default.Send,
                    tint = LocalShareColors.TealAccent,
                    onClick = { onSendFilesNow(listOf(state.currentDirectory)) }
                )
            }
            if (!state.isTv) {
                FocusableOutlinedButton(
                    text = "System Picker",
                    icon = Icons.Default.InsertDriveFile,
                    onClick = onOpenSystemPicker
                )
            }
        }

        // Current path display + Search bar (touch-friendly; optional on TV)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (state.isCategoryScanMode) {
                    "Showing all ${state.activeQuickFolder.label} (${filteredFiles.size})"
                } else {
                    state.currentDirectory?.absolutePath ?: "/"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = LocalShareColors.TealAccent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        if (!state.isTv) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Filter files or folders...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        FocusableOutlinedButton(text = "Clear", onClick = { onSearchChange("") })
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = LocalShareColors.TealAccent,
                    unfocusedBorderColor = LocalShareColors.SurfaceBorder,
                    focusedContainerColor = LocalShareColors.Surface,
                    unfocusedContainerColor = LocalShareColors.Surface
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Multi-Select Action Bar
        if (state.selectedPaths.isNotEmpty()) {
            val selectedFiles = remember(state.selectedPaths) {
                state.selectedPaths.map { File(it) }.filter { it.exists() }
            }
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = LocalShareColors.TealAccent.copy(alpha = 0.16f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, LocalShareColors.TealAccent, RoundedCornerShape(14.dp))
            ) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${selectedFiles.size} selected",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .padding(end = 6.dp)
                    )
                    FocusableButton(
                        text = "Send Now",
                        icon = Icons.Default.Send,
                        onClick = { onSendFilesNow(selectedFiles) }
                    )
                    FocusableButton(
                        text = "Wait to Send",
                        icon = Icons.Default.WifiTethering,
                        containerColor = LocalShareColors.Amber,
                        contentColor = Color(0xFF3B1902),
                        onClick = { onStageFilesToSend(selectedFiles) }
                    )
                    FocusableOutlinedButton(
                        text = "Delete",
                        icon = Icons.Default.Delete,
                        tint = LocalShareColors.Coral,
                        onClick = onDeleteSelected
                    )
                    FocusableOutlinedButton(
                        text = "Cancel",
                        icon = Icons.Default.Close,
                        onClick = onClearSelection
                    )
                }
            }
        }

        // File List
        if (state.isLoadingFiles) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = LocalShareColors.TealAccent)
            }
        } else if (filteredFiles.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.Folder,
                        contentDescription = null,
                        tint = LocalShareColors.TextSecondary,
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = if (!state.hasAllFilesAccess) {
                            "No accessible files here yet — grant Storage Access above"
                        } else {
                            "This folder is empty"
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = LocalShareColors.TextSecondary
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(filteredFiles, key = { it.path }) { item ->
                    val isSelected = item.path in state.selectedPaths
                    FileRowCard(
                        item = item,
                        isSelected = isSelected,
                        onOpen = { onOpenItem(item) },
                        onToggleSelect = { onToggleSelect(item) },
                        onSend = { onSendFilesNow(listOf(item.file)) },
                        onStage = { onStageFilesToSend(listOf(item.file)) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FileRowCard(
    item: FileItem,
    isSelected: Boolean,
    onOpen: () -> Unit,
    onToggleSelect: () -> Unit,
    onSend: () -> Unit,
    onStage: () -> Unit
) {
    val (icon, tint) = when (item.kind) {
        FileKind.FOLDER -> Icons.Default.Folder to LocalShareColors.Amber
        FileKind.VIDEO -> Icons.Default.VideoFile to LocalShareColors.SkyAccent
        FileKind.AUDIO -> Icons.Default.AudioFile to LocalShareColors.Purple
        FileKind.APK -> Icons.Default.Android to LocalShareColors.Emerald
        FileKind.IMAGE -> Icons.Default.Image to LocalShareColors.TealAccent
        FileKind.DOCUMENT -> Icons.Default.Description to Color(0xFF60A5FA)
        FileKind.ARCHIVE -> Icons.Default.FolderZip to Color(0xFFFB923C)
        FileKind.OTHER -> Icons.Default.InsertDriveFile to LocalShareColors.TextSecondary
    }

    FocusableCard(
        onClick = onOpen,
        containerColor = if (isSelected) LocalShareColors.TealAccent.copy(alpha = 0.14f) else LocalShareColors.Surface,
        borderColor = if (isSelected) LocalShareColors.TealAccent else LocalShareColors.SurfaceBorder
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(tint.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = if (item.isDirectory) {
                        "${item.childCount} item(s)"
                    } else {
                        "${item.kind.name} • ${NetworkUtils.formatBytes(item.sizeBytes)}"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (item.kind) {
                    FileKind.VIDEO, FileKind.AUDIO -> {
                        FocusableButton(
                            text = "Play",
                            icon = Icons.Default.PlayArrow,
                            containerColor = tint,
                            onClick = onOpen
                        )
                    }
                    FileKind.APK -> {
                        FocusableButton(
                            text = "Install",
                            icon = Icons.Default.Android,
                            containerColor = LocalShareColors.Emerald,
                            onClick = onOpen
                        )
                    }
                    FileKind.FOLDER -> {
                        FocusableOutlinedButton(
                            text = "Open",
                            icon = Icons.Default.Folder,
                            onClick = onOpen
                        )
                    }
                    else -> Unit
                }

                FocusableOutlinedButton(
                    text = "Send",
                    icon = Icons.Default.Send,
                    tint = LocalShareColors.TealAccent,
                    onClick = onSend
                )
                FocusableOutlinedButton(
                    text = "Offer",
                    icon = Icons.Default.WifiTethering,
                    tint = LocalShareColors.Amber,
                    onClick = onStage
                )
                FocusableOutlinedButton(
                    text = if (isSelected) "Selected" else "Select",
                    icon = if (isSelected) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                    tint = if (isSelected) LocalShareColors.TealAccent else LocalShareColors.TextSecondary,
                    onClick = onToggleSelect
                )
            }
        }
    }
}
