package com.localshare.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import com.localshare.app.ui.components.StatusBadge
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilesScreen(
    state: MainUiState,
    isSendPickerMode: Boolean,
    onBack: () -> Unit,
    onSelectQuickFolder: (QuickFolder) -> Unit,
    onNavigateUp: () -> Unit,
    onRefresh: () -> Unit,
    onSearchChange: (String) -> Unit,
    onOpenItem: (FileItem) -> Unit,
    onToggleSelect: (FileItem) -> Unit,
    onProceedSendSelected: () -> Unit,
    onSendSingleOrFolder: (List<File>) -> Unit,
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

    val firstItemFocus = remember { FocusRequester() }
    LaunchedEffect(state.currentDirectory?.absolutePath, state.activeQuickFolder, filteredFiles.isNotEmpty()) {
        if (state.isTv && filteredFiles.isNotEmpty()) {
            runCatching { firstItemFocus.requestFocus() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                horizontal = if (state.isTv) 36.dp else 16.dp,
                vertical = if (state.isTv) 20.dp else 12.dp
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                FocusableOutlinedButton(
                    text = "Back",
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    onClick = onBack
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = if (isSendPickerMode) "Select Files to Send" else "Files, Media & APKs",
                        style = MaterialTheme.typography.headlineMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isSendPickerMode) {
                            if (state.isTv) {
                                "Press OK on a file to select • Hold OK on a folder to select it"
                            } else {
                                "Tap a file to select • Long-press a folder to select it"
                            }
                        } else {
                            if (state.isTv) {
                                "Press OK to play or install • Hold OK to select for sending"
                            } else {
                                "Tap to play video/audio or install APKs • Long-press to select"
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Storage Permission Banner when full storage access is not yet granted
        if (!state.hasAllFilesAccess) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Storage Permission Needed",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = "Grant All Files Access to browse folders, videos, audio, and APKs across your device.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    FocusableButton(
                        text = "Grant Access",
                        icon = Icons.Default.LockOpen,
                        onClick = onRequestStoragePermission
                    )
                }
            }
        }

        // Quick Category Chips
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

        // Toolbar Row
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!state.isCategoryScanMode) {
                FocusableOutlinedButton(
                    text = "Up Folder",
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    onClick = onNavigateUp
                )
            }
            FocusableOutlinedButton(
                text = "Refresh",
                icon = Icons.Default.Refresh,
                onClick = onRefresh
            )
            if (!state.isTv) {
                FocusableOutlinedButton(
                    text = "System Picker",
                    icon = Icons.AutoMirrored.Filled.InsertDriveFile,
                    onClick = onOpenSystemPicker
                )
            }
        }

        // Current Path Display
        Text(
            text = if (state.isCategoryScanMode) {
                "Showing ${state.activeQuickFolder.label} (${filteredFiles.size})"
            } else {
                state.currentDirectory?.absolutePath ?: "/"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        // Touch Search Box (hidden on TV so D-pad stays clean)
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
                shape = RoundedCornerShape(999.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // File & Folder List
        if (state.isLoadingFiles) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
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
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = if (!state.hasAllFilesAccess) {
                            "No accessible files here yet — grant Storage Access above"
                        } else {
                            "This folder is empty"
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                itemsIndexed(filteredFiles, key = { _, item -> item.path }) { index, item ->
                    val isSelected = item.path in state.selectedPaths
                    FileItemRow(
                        item = item,
                        isSelected = isSelected,
                        isSendPickerMode = isSendPickerMode,
                        isTv = state.isTv,
                        onClick = {
                            if (isSendPickerMode) {
                                if (item.isDirectory) {
                                    onOpenItem(item)
                                } else {
                                    onToggleSelect(item)
                                }
                            } else {
                                if (state.selectedPaths.isNotEmpty() && !item.isDirectory) {
                                    onToggleSelect(item)
                                } else {
                                    onOpenItem(item)
                                }
                            }
                        },
                        onLongClick = {
                            onToggleSelect(item)
                        },
                        modifier = if (index == 0) Modifier.focusRequester(firstItemFocus) else Modifier
                    )
                }
            }
        }

        // Bottom Material You Send Action Bar
        val selectedCount = state.selectedPaths.size
        if (isSendPickerMode || selectedCount > 0) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = if (selectedCount > 0) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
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
                            text = if (selectedCount > 0) {
                                "$selectedCount item(s) selected"
                            } else {
                                "No files or folders selected yet"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = if (selectedCount > 0) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                        if (selectedCount == 0) {
                            Text(
                                text = if (state.isTv) {
                                    "Press OK on files, or hold OK on any folder"
                                } else {
                                    "Tap files, or long-press any folder to select"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(Modifier.width(12.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (selectedCount > 0) {
                            if (!isSendPickerMode) {
                                FocusableOutlinedButton(
                                    text = "Delete",
                                    icon = Icons.Default.Delete,
                                    tint = MaterialTheme.colorScheme.error,
                                    onClick = onDeleteSelected
                                )
                            }
                            FocusableOutlinedButton(
                                text = "Clear",
                                icon = Icons.Default.Close,
                                onClick = onClearSelection
                            )
                        }
                        FocusableButton(
                            text = if (selectedCount > 0) "Send to Device ($selectedCount)" else "Send to Device",
                            icon = Icons.AutoMirrored.Filled.Send,
                            enabled = selectedCount > 0,
                            onClick = onProceedSendSelected
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FileItemRow(
    item: FileItem,
    isSelected: Boolean,
    isSendPickerMode: Boolean,
    isTv: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val icon = when (item.kind) {
        FileKind.FOLDER -> Icons.Default.Folder
        FileKind.VIDEO -> Icons.Default.VideoFile
        FileKind.AUDIO -> Icons.Default.AudioFile
        FileKind.APK -> Icons.Default.Android
        FileKind.IMAGE -> Icons.Default.Image
        FileKind.DOCUMENT -> Icons.Default.Description
        FileKind.ARCHIVE -> Icons.Default.FolderZip
        FileKind.OTHER -> Icons.AutoMirrored.Filled.InsertDriveFile
    }

    val iconBg = when {
        isSelected -> MaterialTheme.colorScheme.primary
        item.kind == FileKind.FOLDER -> MaterialTheme.colorScheme.tertiaryContainer
        item.kind == FileKind.APK -> MaterialTheme.colorScheme.primaryContainer
        item.kind == FileKind.VIDEO || item.kind == FileKind.AUDIO -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val iconTint = when {
        isSelected -> MaterialTheme.colorScheme.onPrimary
        item.kind == FileKind.FOLDER -> MaterialTheme.colorScheme.onTertiaryContainer
        item.kind == FileKind.APK -> MaterialTheme.colorScheme.onPrimaryContainer
        item.kind == FileKind.VIDEO || item.kind == FileKind.AUDIO -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    FocusableCard(
        onClick = onClick,
        onLongClick = onLongClick,
        selected = isSelected,
        cornerRadius = 20.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        val textColor = if (isSelected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        }
        val secondaryColor = if (isSelected) {
            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
            }

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = if (item.isDirectory) {
                    val hint = if (isSendPickerMode) {
                        if (isTv) " • Hold OK to select folder" else " • Long-press to select"
                    } else ""
                    "${item.childCount} item(s)$hint"
                } else {
                    "${item.kind.name} • ${NetworkUtils.formatBytes(item.sizeBytes)}"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.width(12.dp))

            if (isSelected) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusBadge(
                        label = if (item.isDirectory) "Folder Selected" else "Selected",
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            } else if (isSendPickerMode) {
                if (item.isDirectory) {
                    StatusBadge(
                        label = "Open",
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Icon(
                        Icons.Default.RadioButtonUnchecked,
                        contentDescription = "Not selected",
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(24.dp)
                    )
                }
            } else {
                when (item.kind) {
                    FileKind.VIDEO, FileKind.AUDIO -> {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.PlayArrow,
                                contentDescription = "Play",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    FileKind.APK -> {
                        StatusBadge(
                            label = "Install",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    else -> Unit
                }
            }
        }
    }
}
