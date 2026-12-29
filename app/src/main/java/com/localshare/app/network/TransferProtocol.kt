package com.localshare.app.network

import com.localshare.app.data.PendingItemType
import com.localshare.app.data.PresenceBeacon
import com.localshare.app.data.ResolvedTransferFile
import com.localshare.app.data.StagedOffer
import com.localshare.app.data.TransferFileEntry
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException

@Serializable
enum class PacketType {
    STATUS_QUERY,
    STATUS_RESPONSE,
    PUSH_OFFER,
    PULL_REQUEST,
    TRANSFER_DECISION,
    FILE_HEADER,
    TRANSFER_COMPLETE,
    TRANSFER_ERROR
}

@Serializable
data class TransferPacket(
    val type: PacketType,
    val transferId: String = "",
    val senderName: String = "",
    val displayName: String = "",
    val isFolder: Boolean = false,
    val totalBytes: Long = 0L,
    val entries: List<TransferFileEntry> = emptyList(),
    val accepted: Boolean = false,
    val fileIndex: Int = 0,
    val relativePath: String = "",
    val fileSize: Long = 0L,
    val message: String = "",
    val beacon: PresenceBeacon? = null
)

object TransferProtocol {
    const val BUFFER_SIZE = 256 * 1024 // 256 KB fast LAN streaming buffer
    private const val MAX_PACKET_BYTES = 16 * 1024 * 1024 // 16 MB safety cap for JSON frames

    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    @Throws(IOException::class)
    fun writePacket(out: DataOutputStream, packet: TransferPacket) {
        val bytes = json.encodeToString(packet).toByteArray(Charsets.UTF_8)
        out.writeInt(bytes.size)
        out.write(bytes)
        out.flush()
    }

    @Throws(IOException::class)
    fun readPacket(input: DataInputStream): TransferPacket {
        val length = input.readInt()
        if (length <= 0 || length > MAX_PACKET_BYTES) {
            throw IOException("Invalid protocol packet size: $length")
        }
        val bytes = ByteArray(length)
        input.readFully(bytes)
        return json.decodeFromString(bytes.toString(Charsets.UTF_8))
    }

    /**
     * Collects single files, multiple files, or entire folder hierarchies recursively
     * into a ready-to-send [StagedOffer] preserving directory structure.
     */
    fun buildStagedOffer(items: List<File>): StagedOffer {
        require(items.isNotEmpty()) { "At least one file or folder must be selected" }
        val resolved = mutableListOf<ResolvedTransferFile>()
        var totalBytes = 0L
        var fileCount = 0

        for (item in items) {
            if (!item.exists()) continue
            if (item.isDirectory) {
                val rootName = item.name.ifBlank { "Folder" }
                resolved.add(
                    ResolvedTransferFile(
                        entry = TransferFileEntry(
                            relativePath = rootName,
                            size = 0L,
                            isDirectory = true,
                            isApk = false
                        ),
                        file = null
                    )
                )
                collectDirectory(item, rootName, resolved).let { (count, bytes) ->
                    fileCount += count
                    totalBytes += bytes
                }
            } else {
                val size = item.length().coerceAtLeast(0L)
                val isApk = item.extension.equals("apk", ignoreCase = true)
                resolved.add(
                    ResolvedTransferFile(
                        entry = TransferFileEntry(
                            relativePath = item.name,
                            size = size,
                            isDirectory = false,
                            isApk = isApk
                        ),
                        file = item
                    )
                )
                fileCount++
                totalBytes += size
            }
        }

        val isSingleFolder = items.size == 1 && items.first().isDirectory
        val isSingleApk = items.size == 1 && !items.first().isDirectory &&
            items.first().extension.equals("apk", ignoreCase = true)
        val hasAnyFolder = items.any { it.isDirectory }

        val displayName = when {
            items.size == 1 -> items.first().name
            else -> "${items.size} items (${items.first().name}...)"
        }

        val itemType = when {
            isSingleFolder -> PendingItemType.FOLDER
            isSingleApk -> PendingItemType.APK
            items.size == 1 -> PendingItemType.FILE
            hasAnyFolder -> PendingItemType.FOLDER
            else -> PendingItemType.MULTIPLE
        }

        return StagedOffer(
            displayName = displayName,
            itemType = itemType,
            isFolder = hasAnyFolder,
            files = resolved,
            totalBytes = totalBytes,
            fileCount = fileCount
        )
    }

    private fun collectDirectory(
        dir: File,
        prefix: String,
        out: MutableList<ResolvedTransferFile>
    ): Pair<Int, Long> {
        var count = 0
        var bytes = 0L
        val children = dir.listFiles()?.sortedWith(
            compareBy<File>({ !it.isDirectory }, { it.name.lowercase() })
        ).orEmpty()

        for (child in children) {
            val relPath = "$prefix/${child.name}"
            if (child.isDirectory) {
                out.add(
                    ResolvedTransferFile(
                        entry = TransferFileEntry(
                            relativePath = relPath,
                            size = 0L,
                            isDirectory = true,
                            isApk = false
                        ),
                        file = null
                    )
                )
                val (subCount, subBytes) = collectDirectory(child, relPath, out)
                count += subCount
                bytes += subBytes
            } else if (child.isFile) {
                val size = child.length().coerceAtLeast(0L)
                val isApk = child.extension.equals("apk", ignoreCase = true)
                out.add(
                    ResolvedTransferFile(
                        entry = TransferFileEntry(
                            relativePath = relPath,
                            size = size,
                            isDirectory = false,
                            isApk = isApk
                        ),
                        file = child
                    )
                )
                count++
                bytes += size
            }
        }
        return count to bytes
    }

    fun resolveNonCollidingDestination(baseDir: File, relativePath: String, isFolderTransfer: Boolean): File {
        val safePath = NetworkUtils.sanitizeRelativePath(relativePath)
        val target = File(baseDir, safePath)
        target.parentFile?.mkdirs()
        if (isFolderTransfer || !target.exists()) {
            return target
        }
        // For standalone single-file transfers, avoid overwriting existing files
        val parent = target.parentFile ?: baseDir
        val dotIndex = target.name.lastIndexOf('.')
        val stem = if (dotIndex > 0) target.name.substring(0, dotIndex) else target.name
        val ext = if (dotIndex > 0) target.name.substring(dotIndex) else ""
        var counter = 1
        var candidate = File(parent, "${stem}_($counter)$ext")
        while (candidate.exists()) {
            counter++
            candidate = File(parent, "${stem}_($counter)$ext")
        }
        return candidate
    }
}
