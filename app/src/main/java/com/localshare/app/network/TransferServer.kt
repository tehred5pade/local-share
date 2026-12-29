package com.localshare.app.network

import android.util.Log
import com.localshare.app.data.ActiveTransferState
import com.localshare.app.data.DeviceMode
import com.localshare.app.data.IncomingTransferPrompt
import com.localshare.app.data.PresenceBeacon
import com.localshare.app.data.StagedOffer
import com.localshare.app.data.TransferDirection
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class TransferServer(
    private val port: Int = NetworkUtils.TRANSFER_PORT,
    private val beaconProvider: () -> PresenceBeacon,
    private val destinationDirProvider: () -> File,
    private val autoAcceptProvider: () -> Boolean,
    private val stagedOfferProvider: () -> StagedOffer?,
    private val onIncomingPrompt: (IncomingTransferPrompt) -> Unit,
    private val onIncomingPromptTimeout: (String) -> Unit = {},
    private val onTransferProgress: (ActiveTransferState) -> Unit,
    private val onTransferFinished: (ActiveTransferState) -> Unit,
    private val onFileSaved: (File) -> Unit = {}
) {
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private val cancelRequested = AtomicBoolean(false)
    @Volatile
    private var activeClientSocket: Socket? = null

    val boundPort: Int
        get() = serverSocket?.localPort ?: port

    fun start(scope: CoroutineScope) {
        if (acceptJob?.isActive == true) return
        acceptJob = scope.launch(Dispatchers.IO) {
            try {
                val ss = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(port))
                }
                serverSocket = ss
                while (isActive && !ss.isClosed) {
                    val client = try {
                        ss.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch(Dispatchers.IO) {
                        handleClient(client)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "TransferServer failed to bind on port $port", e)
            }
        }
    }

    fun cancelActiveTransfer() {
        cancelRequested.set(true)
        runCatching { activeClientSocket?.close() }
    }

    fun stop() {
        cancelActiveTransfer()
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private suspend fun handleClient(socket: Socket) {
        socket.soTimeout = 30_000
        socket.tcpNoDelay = true
        try {
            val input = DataInputStream(BufferedInputStream(socket.getInputStream(), TransferProtocol.BUFFER_SIZE))
            val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), TransferProtocol.BUFFER_SIZE))
            val firstPacket = TransferProtocol.readPacket(input)

            when (firstPacket.type) {
                PacketType.STATUS_QUERY -> {
                    TransferProtocol.writePacket(
                        output,
                        TransferPacket(
                            type = PacketType.STATUS_RESPONSE,
                            beacon = beaconProvider()
                        )
                    )
                }

                PacketType.PUSH_OFFER -> {
                    handleIncomingPush(socket, input, output, firstPacket)
                }

                PacketType.PULL_REQUEST -> {
                    handleIncomingPull(socket, input, output, firstPacket)
                }

                else -> {
                    TransferProtocol.writePacket(
                        output,
                        TransferPacket(
                            type = PacketType.TRANSFER_ERROR,
                            message = "Unsupported packet type: ${firstPacket.type}"
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Client connection ended: ${e.message}")
        } finally {
            if (activeClientSocket === socket) {
                activeClientSocket = null
            }
            runCatching { socket.close() }
        }
    }

    private suspend fun handleIncomingPush(
        socket: Socket,
        input: DataInputStream,
        output: DataOutputStream,
        offer: TransferPacket
    ) {
        val transferId = offer.transferId.ifBlank { UUID.randomUUID().toString() }
        val fileEntries = offer.entries.filter { !it.isDirectory }
        val containsApk = fileEntries.any { it.isApk }
        val currentBeacon = beaconProvider()

        val shouldAutoAccept = currentBeacon.mode == DeviceMode.WAITING_TO_RECEIVE && autoAcceptProvider()
        var timedOut = false
        val accepted = if (shouldAutoAccept) {
            true
        } else {
            val decision = CompletableDeferred<Boolean>()
            onIncomingPrompt(
                IncomingTransferPrompt(
                    transferId = transferId,
                    senderName = offer.senderName.ifBlank { "Nearby Device" },
                    senderIp = socket.inetAddress.hostAddress ?: "",
                    displayName = offer.displayName.ifBlank { "Files" },
                    isFolder = offer.isFolder,
                    fileCount = fileEntries.size,
                    totalBytes = offer.totalBytes,
                    containsApk = containsApk,
                    createdAtMs = System.currentTimeMillis(),
                    timeoutMs = 60_000L,
                    onRespond = { decision.complete(it) }
                )
            )
            val result = withTimeoutOrNull(60_000L) { decision.await() }
            if (result == null) {
                timedOut = true
                onIncomingPromptTimeout(transferId)
                false
            } else {
                result
            }
        }

        TransferProtocol.writePacket(
            output,
            TransferPacket(
                type = PacketType.TRANSFER_DECISION,
                transferId = transferId,
                accepted = accepted,
                message = when {
                    accepted -> "Accepted"
                    timedOut -> "Confirmation timed out after 1 minute"
                    else -> "Declined by receiver"
                }
            )
        )

        if (!accepted) return

        cancelRequested.set(false)
        activeClientSocket = socket
        socket.soTimeout = 60_000

        val destBaseDir = destinationDirProvider().apply { mkdirs() }
        val savedFiles = mutableListOf<File>()
        var bytesReceivedTotal = 0L
        var filesCompleted = 0
        val startTime = System.currentTimeMillis()
        var lastEmitTime = 0L

        val initialState = ActiveTransferState(
            transferId = transferId,
            direction = TransferDirection.RECEIVING,
            peerName = offer.senderName.ifBlank { "Nearby Device" },
            displayName = offer.displayName,
            currentFileName = fileEntries.firstOrNull()?.relativePath ?: offer.displayName,
            filesCompleted = 0,
            totalFiles = fileEntries.size,
            bytesTransferred = 0L,
            totalBytes = offer.totalBytes,
            bytesPerSecond = 0L
        )
        onTransferProgress(initialState)

        try {
            // Create declared directories first (preserves empty subfolders too)
            for (entry in offer.entries) {
                if (entry.isDirectory) {
                    val dir = File(destBaseDir, NetworkUtils.sanitizeRelativePath(entry.relativePath))
                    dir.mkdirs()
                }
            }

            val buffer = ByteArray(TransferProtocol.BUFFER_SIZE)
            for (index in fileEntries.indices) {
                if (cancelRequested.get()) {
                    throw InterruptedException("Cancelled by user")
                }
                val header = TransferProtocol.readPacket(input)
                if (header.type == PacketType.TRANSFER_ERROR) {
                    throw IllegalStateException(header.message.ifBlank { "Sender aborted transfer" })
                }
                if (header.type != PacketType.FILE_HEADER) {
                    throw IllegalStateException("Expected FILE_HEADER, got ${header.type}")
                }

                val targetFile = TransferProtocol.resolveNonCollidingDestination(
                    baseDir = destBaseDir,
                    relativePath = header.relativePath,
                    isFolderTransfer = offer.isFolder
                )

                var remaining = header.fileSize
                FileOutputStream(targetFile).use { fos ->
                    BufferedOutputStream(fos, TransferProtocol.BUFFER_SIZE).use { bos ->
                        while (remaining > 0L) {
                            if (cancelRequested.get()) {
                                throw InterruptedException("Cancelled by user")
                            }
                            val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                            val read = input.read(buffer, 0, toRead)
                            if (read < 0) {
                                throw IllegalStateException("Unexpected end of stream while receiving ${targetFile.name}")
                            }
                            bos.write(buffer, 0, read)
                            remaining -= read
                            bytesReceivedTotal += read

                            val now = System.currentTimeMillis()
                            if (now - lastEmitTime >= 150L) {
                                lastEmitTime = now
                                val elapsedSec = ((now - startTime).coerceAtLeast(1L)) / 1000.0
                                val speed = (bytesReceivedTotal / elapsedSec).toLong()
                                onTransferProgress(
                                    initialState.copy(
                                        currentFileName = targetFile.name,
                                        filesCompleted = filesCompleted,
                                        bytesTransferred = bytesReceivedTotal,
                                        bytesPerSecond = speed
                                    )
                                )
                            }
                        }
                        bos.flush()
                    }
                }
                savedFiles.add(targetFile)
                onFileSaved(targetFile)
                filesCompleted++

                val now = System.currentTimeMillis()
                val elapsedSec = ((now - startTime).coerceAtLeast(1L)) / 1000.0
                onTransferProgress(
                    initialState.copy(
                        currentFileName = targetFile.name,
                        filesCompleted = filesCompleted,
                        bytesTransferred = bytesReceivedTotal,
                        bytesPerSecond = (bytesReceivedTotal / elapsedSec).toLong()
                    )
                )
            }

            TransferProtocol.writePacket(
                output,
                TransferPacket(
                    type = PacketType.TRANSFER_COMPLETE,
                    transferId = transferId,
                    message = "Received ${savedFiles.size} file(s)"
                )
            )

            val totalElapsedSec = ((System.currentTimeMillis() - startTime).coerceAtLeast(1L)) / 1000.0
            onTransferFinished(
                initialState.copy(
                    currentFileName = savedFiles.lastOrNull()?.name ?: offer.displayName,
                    filesCompleted = filesCompleted,
                    bytesTransferred = bytesReceivedTotal,
                    bytesPerSecond = (bytesReceivedTotal / totalElapsedSec).toLong(),
                    isComplete = true,
                    savedFiles = savedFiles
                )
            )
        } catch (e: Exception) {
            val cancelled = cancelRequested.get() || e is InterruptedException
            runCatching {
                TransferProtocol.writePacket(
                    output,
                    TransferPacket(
                        type = PacketType.TRANSFER_ERROR,
                        transferId = transferId,
                        message = if (cancelled) "Cancelled" else (e.message ?: "Receive failed")
                    )
                )
            }
            onTransferFinished(
                initialState.copy(
                    filesCompleted = filesCompleted,
                    bytesTransferred = bytesReceivedTotal,
                    isCancelled = cancelled,
                    errorMessage = if (cancelled) null else (e.message ?: "Receive failed"),
                    savedFiles = savedFiles
                )
            )
        }
    }

    private fun handleIncomingPull(
        socket: Socket,
        input: DataInputStream,
        output: DataOutputStream,
        request: TransferPacket
    ) {
        val staged = stagedOfferProvider()
        if (staged == null || staged.files.isEmpty()) {
            TransferProtocol.writePacket(
                output,
                TransferPacket(
                    type = PacketType.TRANSFER_ERROR,
                    message = "No files or folders are currently staged for sending"
                )
            )
            return
        }

        val transferId = request.transferId.ifBlank { UUID.randomUUID().toString() }
        val myName = beaconProvider().name
        val peerName = request.senderName.ifBlank { "Nearby Device" }

        cancelRequested.set(false)
        activeClientSocket = socket
        socket.soTimeout = 60_000

        // Send manifest describing all directories and files
        TransferProtocol.writePacket(
            output,
            TransferPacket(
                type = PacketType.PUSH_OFFER,
                transferId = transferId,
                senderName = myName,
                displayName = staged.displayName,
                isFolder = staged.isFolder,
                totalBytes = staged.totalBytes,
                entries = staged.files.map { it.entry }
            )
        )

        val fileItems = staged.files.filter { !it.entry.isDirectory && it.file != null }
        val startTime = System.currentTimeMillis()
        var bytesSentTotal = 0L
        var filesCompleted = 0
        var lastEmitTime = 0L

        val initialState = ActiveTransferState(
            transferId = transferId,
            direction = TransferDirection.SENDING,
            peerName = peerName,
            displayName = staged.displayName,
            currentFileName = fileItems.firstOrNull()?.entry?.relativePath ?: staged.displayName,
            filesCompleted = 0,
            totalFiles = fileItems.size,
            bytesTransferred = 0L,
            totalBytes = staged.totalBytes,
            bytesPerSecond = 0L
        )
        onTransferProgress(initialState)

        try {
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
                                val elapsedSec = ((now - startTime).coerceAtLeast(1L)) / 1000.0
                                onTransferProgress(
                                    initialState.copy(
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
            }

            // Wait for receiver acknowledgement
            val ack = TransferProtocol.readPacket(input)
            if (ack.type != PacketType.TRANSFER_COMPLETE) {
                throw IllegalStateException(ack.message.ifBlank { "Receiver did not confirm completion" })
            }

            val totalElapsedSec = ((System.currentTimeMillis() - startTime).coerceAtLeast(1L)) / 1000.0
            onTransferFinished(
                initialState.copy(
                    currentFileName = fileItems.lastOrNull()?.file?.name ?: staged.displayName,
                    filesCompleted = filesCompleted,
                    bytesTransferred = bytesSentTotal,
                    bytesPerSecond = (bytesSentTotal / totalElapsedSec).toLong(),
                    isComplete = true
                )
            )
        } catch (e: Exception) {
            val cancelled = cancelRequested.get() || e is InterruptedException
            onTransferFinished(
                initialState.copy(
                    filesCompleted = filesCompleted,
                    bytesTransferred = bytesSentTotal,
                    isCancelled = cancelled,
                    errorMessage = if (cancelled) null else (e.message ?: "Send failed")
                )
            )
        }
    }

    companion object {
        private const val TAG = "TransferServer"
    }
}
