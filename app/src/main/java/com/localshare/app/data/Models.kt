package com.localshare.app.data

import kotlinx.serialization.Serializable
import java.io.File

@Serializable
enum class DeviceMode {
    IDLE,
    WAITING_TO_RECEIVE,
    WAITING_TO_SEND,
    TRANSFERRING
}

@Serializable
enum class DeviceType {
    TV,
    PHONE
}

@Serializable
enum class PendingItemType {
    NONE,
    FILE,
    FOLDER,
    APK,
    MULTIPLE
}

@Serializable
data class PresenceBeacon(
    val id: String,
    val name: String,
    val deviceType: DeviceType,
    val transferPort: Int,
    val mode: DeviceMode,
    val pendingItemName: String? = null,
    val pendingItemType: PendingItemType = PendingItemType.NONE,
    val pendingFileCount: Int = 0,
    val pendingTotalBytes: Long = 0L,
    val appVersion: String = "1.0.0",
    val bye: Boolean = false
)

data class PeerDevice(
    val id: String,
    val name: String,
    val ipAddress: String,
    val transferPort: Int,
    val deviceType: DeviceType,
    val mode: DeviceMode,
    val pendingItemName: String? = null,
    val pendingItemType: PendingItemType = PendingItemType.NONE,
    val pendingFileCount: Int = 0,
    val pendingTotalBytes: Long = 0L,
    val appVersion: String = "1.0.0",
    val lastSeenMs: Long = System.currentTimeMillis()
)

@Serializable
data class TransferFileEntry(
    val relativePath: String,
    val size: Long,
    val isDirectory: Boolean = false,
    val isApk: Boolean = false
)

data class ResolvedTransferFile(
    val entry: TransferFileEntry,
    val file: File?
)

data class StagedOffer(
    val displayName: String,
    val itemType: PendingItemType,
    val isFolder: Boolean,
    val files: List<ResolvedTransferFile>,
    val totalBytes: Long,
    val fileCount: Int
)

enum class TransferDirection {
    SENDING,
    RECEIVING
}

data class ActiveTransferState(
    val transferId: String,
    val direction: TransferDirection,
    val peerName: String,
    val displayName: String,
    val currentFileName: String,
    val filesCompleted: Int,
    val totalFiles: Int,
    val bytesTransferred: Long,
    val totalBytes: Long,
    val bytesPerSecond: Long,
    val awaitingConfirmation: Boolean = false,
    val confirmationStartedAtMs: Long = 0L,
    val isComplete: Boolean = false,
    val isCancelled: Boolean = false,
    val errorMessage: String? = null,
    val savedFiles: List<File> = emptyList()
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) {
            (bytesTransferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else if (totalFiles > 0) {
            (filesCompleted.toFloat() / totalFiles.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

data class IncomingTransferPrompt(
    val transferId: String,
    val senderName: String,
    val senderIp: String,
    val displayName: String,
    val isFolder: Boolean,
    val fileCount: Int,
    val totalBytes: Long,
    val containsApk: Boolean,
    val createdAtMs: Long = System.currentTimeMillis(),
    val timeoutMs: Long = 60_000L,
    val onRespond: (Boolean) -> Unit
)

data class CompletedTransferRecord(
    val id: String,
    val direction: TransferDirection,
    val peerName: String,
    val displayName: String,
    val fileCount: Int,
    val totalBytes: Long,
    val savedFiles: List<File>,
    val timestampMs: Long = System.currentTimeMillis()
)

enum class FileKind {
    FOLDER,
    VIDEO,
    AUDIO,
    IMAGE,
    APK,
    DOCUMENT,
    ARCHIVE,
    OTHER
}

data class FileItem(
    val file: File,
    val name: String = file.name,
    val path: String = file.absolutePath,
    val isDirectory: Boolean = file.isDirectory,
    val sizeBytes: Long = if (file.isDirectory) 0L else file.length(),
    val lastModifiedMs: Long = file.lastModified(),
    val childCount: Int = 0,
    val kind: FileKind = FileKind.OTHER
)

enum class QuickFolder(val label: String) {
    RECEIVED("Received"),
    INTERNAL("Storage"),
    DOWNLOADS("Downloads"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    APKS("APKs")
}

data class ApkInfo(
    val file: File,
    val appName: String,
    val packageName: String,
    val versionName: String,
    val sizeBytes: Long
)

data class UpdateInfo(
    val versionName: String,
    val tagName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkAssetName: String,
    val apkSizeBytes: Long,
    val htmlUrl: String
)

enum class MediaMode {
    VIDEO,
    AUDIO
}

data class MediaPlaybackRequest(
    val mode: MediaMode,
    val files: List<File>,
    val startIndex: Int = 0
)
