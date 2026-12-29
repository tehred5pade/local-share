package com.localshare.app.network

import com.localshare.app.data.ActiveTransferState
import com.localshare.app.data.PeerDevice
import com.localshare.app.data.StagedOffer
import com.localshare.app.data.TransferDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class TransferClient {
    private val cancelRequested = AtomicBoolean(false)
    @Volatile
    private var activeSocket: Socket? = null

    fun cancelActiveTransfer() {
        cancelRequested.set(true)
        runCatching { activeSocket?.close() }
    }

    suspend fun queryPeerStatus(ip: String, port: Int = NetworkUtils.TRANSFER_PORT): PeerDevice? =
        withContext(Dispatchers.IO) {
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(ip, port), 3_000)
                    socket.soTimeout = 3_000
                    val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
                    val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
                    TransferProtocol.writePacket(out, TransferPacket(type = PacketType.STATUS_QUERY))
                    val response = TransferProtocol.readPacket(input)
                    val beacon = response.beacon ?: return@withContext null
                    PeerDevice(
                        id = beacon.id,
                        name = beacon.name,
                        ipAddress = ip,
                        transferPort = beacon.transferPort,
                        deviceType = beacon.deviceType,
                        mode = beacon.mode,
                        pendingItemName = beacon.pendingItemName,
                        pendingItemType = beacon.pendingItemType,
                        pendingFileCount = beacon.pendingFileCount,
                        pendingTotalBytes = beacon.pendingTotalBytes,
                        appVersion = beacon.appVersion,
                        lastSeenMs = System.currentTimeMillis()
                    )
                }
            } catch (_: Exception) {
                null
            }
        }

    suspend fun pushOffer(
        peerIp: String,
        peerPort: Int,
        peerName: String,
        senderName: String,
        offer: StagedOffer,
        onProgress: (ActiveTransferState) -> Unit
    ): ActiveTransferState = withContext(Dispatchers.IO) {
        cancelRequested.set(false)
        val transferId = UUID.randomUUID().toString()
        val fileItems = offer.files.filter { !it.entry.isDirectory && it.file != null }

        val initialState = ActiveTransferState(
            transferId = transferId,
            direction = TransferDirection.SENDING,
            peerName = peerName,
            displayName = offer.displayName,
            currentFileName = "Waiting for $peerName to confirm (1 min)...",
            filesCompleted = 0,
            totalFiles = fileItems.size,
            bytesTransferred = 0L,
            totalBytes = offer.totalBytes,
            bytesPerSecond = 0L,
            awaitingConfirmation = true,
            confirmationStartedAtMs = System.currentTimeMillis()
        )
        onProgress(initialState)

        var bytesSentTotal = 0L
        var filesCompleted = 0
        val startTime = System.currentTimeMillis()
        var lastEmitTime = 0L

        try {
            Socket().use { socket ->
                activeSocket = socket
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(peerIp, peerPort), 10_000)
                socket.soTimeout = 70_000

                val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), TransferProtocol.BUFFER_SIZE))
                val input = DataInputStream(BufferedInputStream(socket.getInputStream(), TransferProtocol.BUFFER_SIZE))

                TransferProtocol.writePacket(
                    output,
                    TransferPacket(
                        type = PacketType.PUSH_OFFER,
                        transferId = transferId,
                        senderName = senderName,
                        displayName = offer.displayName,
                        isFolder = offer.isFolder,
                        totalBytes = offer.totalBytes,
                        entries = offer.files.map { it.entry }
                    )
                )

                val decision = TransferProtocol.readPacket(input)
                if (decision.type != PacketType.TRANSFER_DECISION || !decision.accepted) {
                    val reason = decision.message.ifBlank { "Transfer was declined by $peerName" }
                    return@withContext initialState.copy(
                        awaitingConfirmation = false,
                        errorMessage = reason
                    )
                }

                val activeState = initialState.copy(
                    awaitingConfirmation = false,
                    currentFileName = fileItems.firstOrNull()?.file?.name ?: offer.displayName
                )
                onProgress(activeState)

                val transferStart = System.currentTimeMillis()
                val buffer = ByteArray(TransferProtocol.BUFFER_SIZE)

                for ((index, resolved) in fileItems.withIndex()) {
                    if (cancelRequested.get()) throw InterruptedException("Cancelled")
                    val sourceFile = resolved.file ?: continue
                    val fileSize = sourceFile.length()

                    TransferProtocol.writePacket(
                        output,
                        TransferPacket(
                            type = PacketType.FILE_HEADER,
                            transferId = transferId,
                            fileIndex = index,
                            relativePath = resolved.entry.relativePath,
                            fileSize = fileSize
                        )
                    )

                    FileInputStream(sourceFile).use { fis ->
                        BufferedInputStream(fis, TransferProtocol.BUFFER_SIZE).use { bis ->
                            var remaining = fileSize
                            while (remaining > 0L) {
                                if (cancelRequested.get()) throw InterruptedException("Cancelled")
                                val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                                val read = bis.read(buffer, 0, toRead)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                remaining -= read
                                bytesSentTotal += read

                                val now = System.currentTimeMillis()
                                if (now - lastEmitTime >= 150L) {
                                    lastEmitTime = now
                                    val elapsedSec = ((now - transferStart).coerceAtLeast(1L)) / 1000.0
                                    onProgress(
                                        activeState.copy(
                                            currentFileName = sourceFile.name,
                                            filesCompleted = filesCompleted,
                                            bytesTransferred = bytesSentTotal,
                                            bytesPerSecond = (bytesSentTotal / elapsedSec).toLong()
                                        )
                                    )
                                }
                            }
                        }
                    }
                    output.flush()
                    filesCompleted++
                    val now = System.currentTimeMillis()
                    val elapsedSec = ((now - transferStart).coerceAtLeast(1L)) / 1000.0
                    onProgress(
                        activeState.copy(
                            currentFileName = sourceFile.name,
                            filesCompleted = filesCompleted,
                            bytesTransferred = bytesSentTotal,
                            bytesPerSecond = (bytesSentTotal / elapsedSec).toLong()
                        )
                    )
                }

                val completion = TransferProtocol.readPacket(input)
                if (completion.type != PacketType.TRANSFER_COMPLETE) {
                    return@withContext activeState.copy(
                        filesCompleted = filesCompleted,
                        bytesTransferred = bytesSentTotal,
                        errorMessage = completion.message.ifBlank { "Transfer did not complete cleanly" }
                    )
                }

                val totalElapsedSec = ((System.currentTimeMillis() - startTime).coerceAtLeast(1L)) / 1000.0
                activeState.copy(
                    currentFileName = fileItems.lastOrNull()?.file?.name ?: offer.displayName,
                    filesCompleted = filesCompleted,
                    bytesTransferred = bytesSentTotal,
                    bytesPerSecond = (bytesSentTotal / totalElapsedSec).toLong(),
                    isComplete = true
                )
            }
        } catch (e: Exception) {
            val cancelled = cancelRequested.get() || e is InterruptedException
            initialState.copy(
                awaitingConfirmation = false,
                filesCompleted = filesCompleted,
                bytesTransferred = bytesSentTotal,
                isCancelled = cancelled,
                errorMessage = if (cancelled) null else (e.message ?: "Could not connect to $peerName")
            )
        } finally {
            activeSocket = null
        }
    }

    suspend fun pullFromPeer(
        peerIp: String,
        peerPort: Int,
        peerName: String,
        requesterName: String,
        destinationDir: File,
        onProgress: (ActiveTransferState) -> Unit,
        onFileSaved: (File) -> Unit = {}
    ): ActiveTransferState = withContext(Dispatchers.IO) {
        cancelRequested.set(false)
        val transferId = UUID.randomUUID().toString()
        val savedFiles = mutableListOf<File>()
        var bytesReceivedTotal = 0L
        var filesCompleted = 0
        val startTime = System.currentTimeMillis()
        var lastEmitTime = 0L

        var currentState = ActiveTransferState(
            transferId = transferId,
            direction = TransferDirection.RECEIVING,
            peerName = peerName,
            displayName = "Connecting to $peerName...",
            currentFileName = "Requesting offered files...",
            filesCompleted = 0,
            totalFiles = 0,
            bytesTransferred = 0L,
            totalBytes = 0L,
            bytesPerSecond = 0L
        )
        onProgress(currentState)

        try {
            Socket().use { socket ->
                activeSocket = socket
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(peerIp, peerPort), 10_000)
                socket.soTimeout = 60_000

                val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), TransferProtocol.BUFFER_SIZE))
                val input = DataInputStream(BufferedInputStream(socket.getInputStream(), TransferProtocol.BUFFER_SIZE))

                TransferProtocol.writePacket(
                    output,
                    TransferPacket(
                        type = PacketType.PULL_REQUEST,
                        transferId = transferId,
                        senderName = requesterName
                    )
                )

                val offer = TransferProtocol.readPacket(input)
                if (offer.type == PacketType.TRANSFER_ERROR) {
                    return@withContext currentState.copy(
                        errorMessage = offer.message.ifBlank { "$peerName has nothing staged to send" }
                    )
                }
                if (offer.type != PacketType.PUSH_OFFER) {
                    return@withContext currentState.copy(errorMessage = "Unexpected response from $peerName")
                }

                val fileEntries = offer.entries.filter { !it.isDirectory }
                currentState = currentState.copy(
                    displayName = offer.displayName,
                    currentFileName = fileEntries.firstOrNull()?.relativePath ?: offer.displayName,
                    totalFiles = fileEntries.size,
                    totalBytes = offer.totalBytes
                )
                onProgress(currentState)

                destinationDir.mkdirs()
                for (entry in offer.entries) {
                    if (entry.isDirectory) {
                        File(destinationDir, NetworkUtils.sanitizeRelativePath(entry.relativePath)).mkdirs()
                    }
                }

                val buffer = ByteArray(TransferProtocol.BUFFER_SIZE)
                for (i in fileEntries.indices) {
                    if (cancelRequested.get()) throw InterruptedException("Cancelled")
                    val header = TransferProtocol.readPacket(input)
                    if (header.type != PacketType.FILE_HEADER) {
                        throw IllegalStateException("Expected FILE_HEADER, got ${header.type}")
                    }

                    val targetFile = TransferProtocol.resolveNonCollidingDestination(
                        baseDir = destinationDir,
                        relativePath = header.relativePath,
                        isFolderTransfer = offer.isFolder
                    )

                    var remaining = header.fileSize
                    FileOutputStream(targetFile).use { fos ->
                        BufferedOutputStream(fos, TransferProtocol.BUFFER_SIZE).use { bos ->
                            while (remaining > 0L) {
                                if (cancelRequested.get()) throw InterruptedException("Cancelled")
                                val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                                val read = input.read(buffer, 0, toRead)
                                if (read < 0) throw IllegalStateException("Connection dropped mid-file")
                                bos.write(buffer, 0, read)
                                remaining -= read
                                bytesReceivedTotal += read

                                val now = System.currentTimeMillis()
                                if (now - lastEmitTime >= 150L) {
                                    lastEmitTime = now
                                    val elapsedSec = ((now - startTime).coerceAtLeast(1L)) / 1000.0
                                    currentState = currentState.copy(
                                        currentFileName = targetFile.name,
                                        filesCompleted = filesCompleted,
                                        bytesTransferred = bytesReceivedTotal,
                                        bytesPerSecond = (bytesReceivedTotal / elapsedSec).toLong()
                                    )
                                    onProgress(currentState)
                                }
                            }
                            bos.flush()
                        }
                    }

                    savedFiles.add(targetFile)
                    onFileSaved(targetFile)
                    filesCompleted++

                    val elapsedSec = ((System.currentTimeMillis() - startTime).coerceAtLeast(1L)) / 1000.0
                    currentState = currentState.copy(
                        currentFileName = targetFile.name,
                        filesCompleted = filesCompleted,
                        bytesTransferred = bytesReceivedTotal,
                        bytesPerSecond = (bytesReceivedTotal / elapsedSec).toLong()
                    )
                    onProgress(currentState)
                }

                TransferProtocol.writePacket(
                    output,
                    TransferPacket(
                        type = PacketType.TRANSFER_COMPLETE,
                        transferId = transferId,
                        message = "Pulled ${savedFiles.size} file(s)"
                    )
                )

                val totalElapsedSec = ((System.currentTimeMillis() - startTime).coerceAtLeast(1L)) / 1000.0
                currentState.copy(
                    currentFileName = savedFiles.lastOrNull()?.name ?: offer.displayName,
                    filesCompleted = filesCompleted,
                    bytesTransferred = bytesReceivedTotal,
                    bytesPerSecond = (bytesReceivedTotal / totalElapsedSec).toLong(),
                    isComplete = true,
                    savedFiles = savedFiles
                )
            }
        } catch (e: Exception) {
            val cancelled = cancelRequested.get() || e is InterruptedException
            currentState.copy(
                filesCompleted = filesCompleted,
                bytesTransferred = bytesReceivedTotal,
                isCancelled = cancelled,
                errorMessage = if (cancelled) null else (e.message ?: "Failed to pull from $peerName"),
                savedFiles = savedFiles
            )
        } finally {
            activeSocket = null
        }
    }
}
