package com.localshare.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.CircularProgressIndicator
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

@Composable
fun FilesScreen(
    state: MainUiState,
    isSendPickerMode: Boolean,
    onSelectQuickFolder: (QuickFolder) -> Unit,
    onOpenItem: (FileItem) -> Unit,
    onToggleSelect: (FileItem) -> Unit,
    onProceedSendSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
    onClearSelection: () -> Unit,
    onRequestStoragePermission: () -> Unit
) {
    val firstItemFocus = remember { FocusRequester() }
    LaunchedEffect(state.currentDirectory?.absolutePath, state.activeQuickFolder, state.files.isNotEmpty()) {
        if (state.isTv && state.files.isNotEmpty()) {
            runCatching { firstItemFocus.requestFocus() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                horizontal = if (state.isTv) 36.dp else 16.dp,
                vertical = if (state.isTv) 20.dp else 14.dp
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Clean Header — no top buttons; Android/TV back gesture & back button handle going back
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = if (isSendPickerMode) "Storage" else "Files, Media & APKs",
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

        // Storage Permission Banner when All Files Access is not yet granted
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

        // Category chips ONLY in the general Media/APKs library (NOT when clicking Send)
        if (!isSendPickerMode) {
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
        }

        // Current Path Display
        Text(
            text = if (state.isCategoryScanMode) {
                "Showing ${state.activeQuickFolder.label} (${state.files.size})"
            } else {
                state.currentDirectory?.absolutePath ?: "/"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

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
        } else if (state.files.isEmpty()) {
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
                            "Grant Storage Access above to browse device files"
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
                itemsIndexed(state.files, key = { _, item -> item.path }) { index, item ->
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
                                "Select files or folders"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = if (selectedCount > 0) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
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
                            text = if (selectedCount > 0) "Send ($selectedCount)" else "Send",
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
