package com.localshare.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.localshare.app.BuildConfig
import com.localshare.app.data.ActiveTransferState
import com.localshare.app.data.ApkInfo
import com.localshare.app.data.CompletedTransferRecord
import com.localshare.app.data.DeviceMode
import com.localshare.app.data.DeviceType
import com.localshare.app.data.FileItem
import com.localshare.app.data.FileKind
import com.localshare.app.data.IncomingTransferPrompt
import com.localshare.app.data.MediaMode
import com.localshare.app.data.MediaPlaybackRequest
import com.localshare.app.data.PeerDevice
import com.localshare.app.data.PendingItemType
import com.localshare.app.data.PreferencesStore
import com.localshare.app.data.PresenceBeacon
import com.localshare.app.data.QuickFolder
import com.localshare.app.data.StagedOffer
import com.localshare.app.data.TransferDirection
import com.localshare.app.data.UpdateInfo
import com.localshare.app.files.FileBrowserRepository
import com.localshare.app.files.StoragePermissions
import com.localshare.app.installer.ApkInstallResult
import com.localshare.app.installer.ApkInstaller
import com.localshare.app.network.DiscoveryManager
import com.localshare.app.network.NetworkUtils
import com.localshare.app.network.TransferClient
import com.localshare.app.network.TransferForegroundService
import com.localshare.app.network.TransferProtocol
import com.localshare.app.network.TransferServer
import com.localshare.app.updater.GitHubUpdater
import com.localshare.app.updater.UpdateCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class AppScreen {
    HOME,
    RECEIVE_WAITING,
    SEND_PICKER,
    SEND_WAITING,
    FILES_BROWSE,
    SETTINGS
}

data class MainUiState(
    val screen: AppScreen = AppScreen.HOME,
    val isTv: Boolean = false,
    val deviceName: String = "",
    val deviceType: DeviceType = DeviceType.PHONE,
    val localIp: String? = null,
    val deviceMode: DeviceMode = DeviceMode.IDLE,
    val autoAcceptInReceiveMode: Boolean = false,
    val autoCheckUpdates: Boolean = true,
    val peers: List<PeerDevice> = emptyList(),
    val stagedOffer: StagedOffer? = null,
    val activeTransfer: ActiveTransferState? = null,
    val recentTransfers: List<CompletedTransferRecord> = emptyList(),
    val incomingPrompt: IncomingTransferPrompt? = null,
    val showManualIpDialog: Boolean = false,
    // File browser
    val hasAllFilesAccess: Boolean = false,
    val hasMediaAccess: Boolean = false,
    val canInstallApks: Boolean = false,
    val activeQuickFolder: QuickFolder = QuickFolder.INTERNAL,
    val currentDirectory: File? = null,
    val isCategoryScanMode: Boolean = false,
    val files: List<FileItem> = emptyList(),
    val isLoadingFiles: Boolean = false,
    val searchQuery: String = "",
    val selectedPaths: Set<String> = emptySet(),
    val inspectedApk: ApkInfo? = null,
    val pendingApkAfterPermission: File? = null,
    // Media player
    val activeMedia: MediaPlaybackRequest? = null,
    // GitHub Auto-Update
    val isCheckingUpdates: Boolean = false,
    val availableUpdate: UpdateInfo? = null,
    val showUpdateDialog: Boolean = false,
    val updateStatusMessage: String? = null,
    val isDownloadingUpdate: Boolean = false,
    val updateDownloadFraction: Float = 0f,
    val updateDownloadDetail: String = ""
) {
    val readyReceivers: List<PeerDevice>
        get() = peers.filter { it.mode == DeviceMode.WAITING_TO_RECEIVE }

    val readySenders: List<PeerDevice>
        get() = peers.filter { it.mode == DeviceMode.WAITING_TO_SEND }
}

sealed class UiEvent {
    data class ShowMessage(val text: String) : UiEvent()
    data object RequestAllFilesAccess : UiEvent()
    data object RequestInstallPermission : UiEvent()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    private val prefs = PreferencesStore(context)
    private val fileRepo = FileBrowserRepository(context)
    private val transferClient = TransferClient()

    private val deviceId = prefs.getDeviceId()
    private val deviceType = NetworkUtils.getDeviceType(context)
    private val isTv = NetworkUtils.isTelevision(context)

    private val _uiState = MutableStateFlow(
        MainUiState(
            screen = AppScreen.HOME,
            isTv = isTv,
            deviceName = prefs.getDeviceName(),
            deviceType = deviceType,
            localIp = NetworkUtils.getLocalIpv4Address(),
            autoAcceptInReceiveMode = prefs.getAutoAcceptInReceiveMode(),
            autoCheckUpdates = prefs.getAutoCheckUpdates(),
            hasAllFilesAccess = StoragePermissions.hasAllFilesAccess(context),
            hasMediaAccess = StoragePermissions.hasMediaAccess(context),
            canInstallApks = StoragePermissions.canInstallPackages(context),
            currentDirectory = fileRepo.getExternalRootDir()
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private val transferServer = TransferServer(
        port = NetworkUtils.TRANSFER_PORT,
        beaconProvider = { buildCurrentBeacon() },
        destinationDirProvider = { fileRepo.getReceivedDir() },
        autoAcceptProvider = { _uiState.value.autoAcceptInReceiveMode },
        stagedOfferProvider = { _uiState.value.stagedOffer },
        onIncomingPrompt = { prompt ->
            _uiState.update { it.copy(incomingPrompt = prompt) }
        },
        onIncomingPromptTimeout = { timedOutId ->
            _uiState.update { state ->
                if (state.incomingPrompt?.transferId == timedOutId) {
                    state.copy(incomingPrompt = null)
                } else {
                    state
                }
            }
            _events.tryEmit(UiEvent.ShowMessage("Incoming transfer timed out after 1 minute"))
        },
        onTransferProgress = { progress ->
            handleTransferProgress(progress)
        },
        onTransferFinished = { finalState ->
            handleTransferFinished(finalState)
        },
        onFileSaved = { file ->
            fileRepo.notifyMediaScanner(file)
        }
    )

    private val discoveryManager = DiscoveryManager(
        context = context,
        localDeviceId = deviceId,
        transferClient = transferClient,
        beaconProvider = { buildCurrentBeacon() }
    )

    init {
        transferServer.start(viewModelScope)
        discoveryManager.start(viewModelScope)

        viewModelScope.launch {
            discoveryManager.peers.collect { peerList ->
                _uiState.update { it.copy(peers = peerList) }
            }
        }

        // Refresh local Wi-Fi IP periodically
        viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                val ip = NetworkUtils.getLocalIpv4Address()
                if (ip != _uiState.value.localIp) {
                    _uiState.update { it.copy(localIp = ip) }
                }
                delay(4_000L)
            }
        }

        if (prefs.getAutoCheckUpdates()) {
            checkForUpdates(silentIfUpToDate = true)
        }
    }

    override fun onCleared() {
        super.onCleared()
        discoveryManager.stop()
        transferServer.stop()
        TransferForegroundService.stop(context)
    }

    private fun buildCurrentBeacon(): PresenceBeacon {
        val state = _uiState.value
        val transfer = state.activeTransfer
        val isActivelyTransferring = transfer != null && !transfer.isComplete &&
            !transfer.isCancelled && transfer.errorMessage == null && !transfer.awaitingConfirmation
        val effectiveMode = if (isActivelyTransferring) DeviceMode.TRANSFERRING else state.deviceMode
        val staged = state.stagedOffer
        return PresenceBeacon(
            id = deviceId,
            name = state.deviceName,
            deviceType = state.deviceType,
            transferPort = transferServer.boundPort,
            mode = effectiveMode,
            pendingItemName = if (effectiveMode == DeviceMode.WAITING_TO_SEND) staged?.displayName else null,
            pendingItemType = if (effectiveMode == DeviceMode.WAITING_TO_SEND) {
                staged?.itemType ?: PendingItemType.NONE
            } else {
                PendingItemType.NONE
            },
            pendingFileCount = if (effectiveMode == DeviceMode.WAITING_TO_SEND) staged?.fileCount ?: 0 else 0,
            pendingTotalBytes = if (effectiveMode == DeviceMode.WAITING_TO_SEND) staged?.totalBytes ?: 0L else 0L,
            appVersion = BuildConfig.VERSION_NAME
        )
    }

    // --- Top-level Navigation ---

    fun goHome() {
        val isTransferActive = _uiState.value.activeTransfer?.let {
            !it.isComplete && !it.isCancelled && it.errorMessage == null
        } == true
        if (isTransferActive) {
            cancelActiveTransfer()
        }
        _uiState.update {
            it.copy(
                screen = AppScreen.HOME,
                deviceMode = DeviceMode.IDLE,
                stagedOffer = null,
                activeTransfer = null,
                selectedPaths = emptySet()
            )
        }
        discoveryManager.sendImmediateBeacon()
    }

    fun openReceiveWindow() {
        _uiState.update {
            it.copy(
                screen = AppScreen.RECEIVE_WAITING,
                deviceMode = DeviceMode.WAITING_TO_RECEIVE,
                stagedOffer = null,
                activeTransfer = null
            )
        }
        discoveryManager.sendImmediateBeacon()
    }

    fun openSendFileBrowser() {
        val startCategory = if (StoragePermissions.hasAllFilesAccess(context)) {
            QuickFolder.INTERNAL
        } else {
            QuickFolder.DOWNLOADS
        }
        _uiState.update {
            it.copy(
                screen = AppScreen.SEND_PICKER,
                deviceMode = DeviceMode.IDLE,
                stagedOffer = null,
                activeTransfer = null,
                selectedPaths = emptySet()
            )
        }
        discoveryManager.sendImmediateBeacon()
        loadQuickFolder(startCategory)
    }

    fun openFilesLibrary(initialFolder: QuickFolder = QuickFolder.RECEIVED) {
        _uiState.update {
            it.copy(
                screen = AppScreen.FILES_BROWSE,
                deviceMode = DeviceMode.IDLE,
                selectedPaths = emptySet()
            )
        }
        discoveryManager.sendImmediateBeacon()
        loadQuickFolder(initialFolder)
    }

    fun openSettings() {
        _uiState.update { it.copy(screen = AppScreen.SETTINGS) }
    }

    fun navigateBackFromCurrentScreen(): Boolean {
        val state = _uiState.value
        if (state.activeMedia != null) {
            closeMediaPlayer()
            return true
        }
        return when (state.screen) {
            AppScreen.HOME -> false
            AppScreen.SEND_WAITING -> {
                val transferRunning = state.activeTransfer?.let {
                    !it.isComplete && !it.isCancelled && it.errorMessage == null
                } == true
                if (transferRunning) {
                    cancelActiveTransfer()
                }
                _uiState.update {
                    it.copy(
                        screen = AppScreen.SEND_PICKER,
                        deviceMode = DeviceMode.IDLE,
                        stagedOffer = null,
                        activeTransfer = null
                    )
                }
                discoveryManager.sendImmediateBeacon()
                true
            }
            AppScreen.SEND_PICKER, AppScreen.FILES_BROWSE -> {
                val current = state.currentDirectory
                val root = fileRepo.getExternalRootDir()
                if (!state.isCategoryScanMode && current != null && current.absolutePath != root.absolutePath) {
                    val parent = current.parentFile
                    if (parent != null && parent.canRead() && current.absolutePath.startsWith(root.absolutePath)) {
                        openDirectory(parent)
                        return true
                    }
                }
                goHome()
                true
            }
            AppScreen.RECEIVE_WAITING, AppScreen.SETTINGS -> {
                goHome()
                true
            }
        }
    }

    fun refreshPermissionsAndResume() {
        val allFiles = StoragePermissions.hasAllFilesAccess(context)
        val media = StoragePermissions.hasMediaAccess(context)
        val canInstall = StoragePermissions.canInstallPackages(context)
        val pendingApk = _uiState.value.pendingApkAfterPermission

        _uiState.update {
            it.copy(
                hasAllFilesAccess = allFiles,
                hasMediaAccess = media,
                canInstallApks = canInstall,
                localIp = NetworkUtils.getLocalIpv4Address()
            )
        }
        if (_uiState.value.screen == AppScreen.SEND_PICKER || _uiState.value.screen == AppScreen.FILES_BROWSE) {
            refreshCurrentFiles()
        }

        if (canInstall && pendingApk != null) {
            _uiState.update { it.copy(pendingApkAfterPermission = null) }
            installApk(pendingApk)
        }
    }

    // --- Send & Receive Flows ---

    fun proceedToSendSelectedFiles() {
        val files = getSelectedFiles()
        if (files.isEmpty()) {
            _events.tryEmit(UiEvent.ShowMessage("Select at least one file or folder first"))
            return
        }
        proceedToSendFiles(files)
    }

    fun proceedToSendFiles(files: List<File>) {
        if (files.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val offer = runCatching { TransferProtocol.buildStagedOffer(files) }.getOrNull()
            if (offer == null || offer.files.isEmpty()) {
                _events.tryEmit(UiEvent.ShowMessage("No readable files found in selection"))
                return@launch
            }
            _uiState.update {
                it.copy(
                    stagedOffer = offer,
                    deviceMode = DeviceMode.WAITING_TO_SEND,
                    activeTransfer = null,
                    screen = AppScreen.SEND_WAITING
                )
            }
            discoveryManager.sendImmediateBeacon()
        }
    }

    fun handleIncomingSharedUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _events.tryEmit(UiEvent.ShowMessage("Preparing shared file(s)..."))
            val files = fileRepo.materializeUrisToCache(uris)
            if (files.isNotEmpty()) {
                proceedToSendFiles(files)
            } else {
                _events.tryEmit(UiEvent.ShowMessage("Could not read shared item(s)"))
            }
        }
    }

    fun sendStagedOfferToPeer(peer: PeerDevice) {
        val offer = _uiState.value.stagedOffer ?: return
        viewModelScope.launch {
            val finalState = transferClient.pushOffer(
                peerIp = peer.ipAddress,
                peerPort = peer.transferPort,
                peerName = peer.name,
                senderName = _uiState.value.deviceName,
                offer = offer,
                onProgress = { progress -> handleTransferProgress(progress) }
            )
            handleTransferFinished(finalState)
        }
    }

    fun pullFromPeer(peer: PeerDevice) {
        viewModelScope.launch {
            val destDir = fileRepo.getReceivedDir()
            val finalState = transferClient.pullFromPeer(
                peerIp = peer.ipAddress,
                peerPort = peer.transferPort,
                peerName = peer.name,
                requesterName = _uiState.value.deviceName,
                destinationDir = destDir,
                onProgress = { progress -> handleTransferProgress(progress) },
                onFileSaved = { saved -> fileRepo.notifyMediaScanner(saved) }
            )
            handleTransferFinished(finalState)
        }
    }

    fun respondToIncomingTransfer(accept: Boolean) {
        val prompt = _uiState.value.incomingPrompt ?: return
        _uiState.update { it.copy(incomingPrompt = null) }
        if (accept) {
            _uiState.update { it.copy(screen = AppScreen.RECEIVE_WAITING) }
        }
        prompt.onRespond(accept)
    }

    fun cancelActiveTransfer() {
        transferServer.cancelActiveTransfer()
        transferClient.cancelActiveTransfer()
        TransferForegroundService.stop(context)
    }

    fun resetForAnotherReceive() {
        _uiState.update {
            it.copy(
                activeTransfer = null,
                deviceMode = DeviceMode.WAITING_TO_RECEIVE,
                screen = AppScreen.RECEIVE_WAITING
            )
        }
        discoveryManager.sendImmediateBeacon()
    }

    private fun handleTransferProgress(progress: ActiveTransferState) {
        _uiState.update { it.copy(activeTransfer = progress) }
        val pct = (progress.progressFraction * 100).toInt()
        val label = if (progress.direction == TransferDirection.SENDING) {
            "Sending to ${progress.peerName}"
        } else {
            "Receiving from ${progress.peerName}"
        }
        TransferForegroundService.update(
            context = context,
            title = label,
            detail = if (progress.awaitingConfirmation) {
                "Waiting for confirmation..."
            } else {
                "${progress.currentFileName} (${NetworkUtils.formatSpeed(progress.bytesPerSecond)})"
            },
            progressPercent = if (progress.awaitingConfirmation) -1 else pct
        )
    }

    private fun handleTransferFinished(finalState: ActiveTransferState) {
        TransferForegroundService.stop(context)
        _uiState.update { state ->
            val updatedHistory = if (finalState.isComplete) {
                val record = CompletedTransferRecord(
                    id = finalState.transferId,
                    direction = finalState.direction,
                    peerName = finalState.peerName,
                    displayName = finalState.displayName,
                    fileCount = finalState.filesCompleted,
                    totalBytes = finalState.bytesTransferred,
                    savedFiles = finalState.savedFiles
                )
                (listOf(record) + state.recentTransfers).take(15)
            } else {
                state.recentTransfers
            }
            state.copy(
                activeTransfer = finalState,
                recentTransfers = updatedHistory
            )
        }
        discoveryManager.sendImmediateBeacon()

        when {
            finalState.isComplete -> {
                val verb = if (finalState.direction == TransferDirection.RECEIVING) "Received" else "Sent"
                _events.tryEmit(UiEvent.ShowMessage("$verb ${finalState.displayName}"))
            }
            finalState.isCancelled -> {
                _events.tryEmit(UiEvent.ShowMessage("Transfer cancelled"))
            }
            finalState.errorMessage != null -> {
                _events.tryEmit(UiEvent.ShowMessage(finalState.errorMessage))
            }
        }
    }

    // --- Manual IP Connect ---

    fun setShowManualIpDialog(show: Boolean) {
        _uiState.update { it.copy(showManualIpDialog = show) }
    }

    fun connectManualIp(rawIp: String) {
        val cleaned = rawIp.trim()
        if (cleaned.isEmpty()) return
        val parts = cleaned.split(':')
        val ip = parts[0].trim()
        val port = parts.getOrNull(1)?.toIntOrNull() ?: NetworkUtils.TRANSFER_PORT
        _uiState.update { it.copy(showManualIpDialog = false) }
        viewModelScope.launch {
            val peer = transferClient.queryPeerStatus(ip, port)
            if (peer != null) {
                discoveryManager.upsertManualPeer(peer)
                _events.tryEmit(UiEvent.ShowMessage("Connected to ${peer.name} ($ip)"))
            } else {
                _events.tryEmit(UiEvent.ShowMessage("No Local Share device responded at $ip:$port"))
            }
        }
    }

    // --- File Browser ---

    fun loadQuickFolder(category: QuickFolder) {
        _uiState.update {
            it.copy(
                activeQuickFolder = category,
                isCategoryScanMode = category in setOf(QuickFolder.VIDEOS, QuickFolder.AUDIO, QuickFolder.APKS),
                isLoadingFiles = true,
                searchQuery = ""
            )
        }
        viewModelScope.launch {
            val (dir, items) = fileRepo.loadQuickCategory(category)
            _uiState.update {
                it.copy(
                    currentDirectory = dir,
                    files = items,
                    isLoadingFiles = false
                )
            }
        }
    }

    fun openDirectory(dir: File) {
        if (!dir.exists() || !dir.isDirectory) return
        _uiState.update {
            it.copy(
                currentDirectory = dir,
                isCategoryScanMode = false,
                isLoadingFiles = true,
                searchQuery = ""
            )
        }
        viewModelScope.launch {
            val items = fileRepo.listDirectory(dir)
            _uiState.update {
                it.copy(files = items, isLoadingFiles = false)
            }
        }
    }

    fun navigateUpDirectory() {
        val current = _uiState.value.currentDirectory ?: return
        val root = fileRepo.getExternalRootDir()
        if (current.absolutePath == root.absolutePath) return
        val parent = current.parentFile ?: return
        if (parent.canRead()) {
            openDirectory(parent)
        }
    }

    fun refreshCurrentFiles() {
        val state = _uiState.value
        if (state.isCategoryScanMode) {
            loadQuickFolder(state.activeQuickFolder)
        } else {
            val dir = state.currentDirectory ?: fileRepo.getReceivedDir()
            openDirectory(dir)
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun toggleSelectItem(item: FileItem) {
        toggleSelectPath(item.path, item.name, item.isDirectory)
    }

    fun toggleSelectPath(path: String, label: String = File(path).name, isDir: Boolean = File(path).isDirectory) {
        var added = false
        _uiState.update { state ->
            val next = state.selectedPaths.toMutableSet()
            if (next.add(path)) {
                added = true
            } else {
                next.remove(path)
            }
            state.copy(selectedPaths = next)
        }
        if (isDir) {
            _events.tryEmit(
                UiEvent.ShowMessage(
                    if (added) "Selected folder: $label" else "Deselected folder: $label"
                )
            )
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedPaths = emptySet()) }
    }

    fun getSelectedFiles(): List<File> {
        val paths = _uiState.value.selectedPaths
        return paths.map { File(it) }.filter { it.exists() }
    }

    fun deleteSelectedFiles() {
        val targets = getSelectedFiles()
        if (targets.isEmpty()) return
        viewModelScope.launch {
            var count = 0
            for (f in targets) {
                if (fileRepo.deleteItem(f)) count++
            }
            _uiState.update { it.copy(selectedPaths = emptySet()) }
            _events.tryEmit(UiEvent.ShowMessage("Deleted $count item(s)"))
            refreshCurrentFiles()
        }
    }

    // --- Media Playback (Video & Audio) ---

    fun openFileInBrowseMode(item: FileItem) {
        when (item.kind) {
            FileKind.FOLDER -> openDirectory(item.file)
            FileKind.VIDEO -> playVideo(item.file)
            FileKind.AUDIO -> playAudio(item.file)
            FileKind.APK -> inspectApk(item.file)
            else -> {
                val opened = ApkInstaller.openFileWithExternalApp(
                    context,
                    item.file,
                    NetworkUtils.getMimeType(item.file)
                )
                if (!opened) {
                    proceedToSendFiles(listOf(item.file))
                }
            }
        }
    }

    fun playVideo(file: File) {
        viewModelScope.launch {
            val playlist = fileRepo.getSiblingMediaFiles(file, FileKind.VIDEO)
            val index = playlist.indexOfFirst { it.absolutePath == file.absolutePath }.coerceAtLeast(0)
            _uiState.update {
                it.copy(
                    activeMedia = MediaPlaybackRequest(
                        mode = MediaMode.VIDEO,
                        files = playlist,
                        startIndex = index
                    )
                )
            }
        }
    }

    fun playAudio(file: File) {
        viewModelScope.launch {
            val playlist = fileRepo.getSiblingMediaFiles(file, FileKind.AUDIO)
            val index = playlist.indexOfFirst { it.absolutePath == file.absolutePath }.coerceAtLeast(0)
            _uiState.update {
                it.copy(
                    activeMedia = MediaPlaybackRequest(
                        mode = MediaMode.AUDIO,
                        files = playlist,
                        startIndex = index
                    )
                )
            }
        }
    }

    fun closeMediaPlayer() {
        _uiState.update { it.copy(activeMedia = null) }
    }

    // --- APK Inspection & Installation ---

    fun inspectApk(file: File) {
        viewModelScope.launch(Dispatchers.IO) {
            val info = ApkInstaller.inspectApk(context, file)
            _uiState.update { it.copy(inspectedApk = info) }
        }
    }

    fun dismissApkDialog() {
        _uiState.update { it.copy(inspectedApk = null) }
    }

    fun installApk(file: File) {
        _uiState.update { it.copy(inspectedApk = null) }
        when (val result = ApkInstaller.installApk(context, file)) {
            ApkInstallResult.LaunchedInstaller -> {
                _events.tryEmit(UiEvent.ShowMessage("Opening Android installer for ${file.name}"))
            }
            ApkInstallResult.NeedsInstallPermission -> {
                _uiState.update { it.copy(pendingApkAfterPermission = file) }
                _events.tryEmit(UiEvent.ShowMessage("Allow 'Install unknown apps' for Local Share, then return"))
                _events.tryEmit(UiEvent.RequestInstallPermission)
            }
            is ApkInstallResult.Error -> {
                _events.tryEmit(UiEvent.ShowMessage(result.message))
            }
        }
    }

    // --- Settings ---

    fun updateDeviceName(newName: String) {
        val cleaned = newName.trim().take(40)
        if (cleaned.isEmpty()) return
        prefs.setDeviceName(cleaned)
        _uiState.update { it.copy(deviceName = cleaned) }
        discoveryManager.sendImmediateBeacon()
        _events.tryEmit(UiEvent.ShowMessage("Device renamed to $cleaned"))
    }

    fun setAutoAcceptInReceiveMode(enabled: Boolean) {
        prefs.setAutoAcceptInReceiveMode(enabled)
        _uiState.update { it.copy(autoAcceptInReceiveMode = enabled) }
    }

    fun setAutoCheckUpdates(enabled: Boolean) {
        prefs.setAutoCheckUpdates(enabled)
        _uiState.update { it.copy(autoCheckUpdates = enabled) }
    }

    fun requestAllFilesPermission() {
        _events.tryEmit(UiEvent.RequestAllFilesAccess)
    }

    fun requestInstallUnknownAppsPermission() {
        _events.tryEmit(UiEvent.RequestInstallPermission)
    }

    // --- GitHub Auto-Updater ---

    fun checkForUpdates(silentIfUpToDate: Boolean = false) {
        if (_uiState.value.isCheckingUpdates) return
        _uiState.update { it.copy(isCheckingUpdates = true, updateStatusMessage = "Checking GitHub Releases...") }
        viewModelScope.launch {
            when (val result = GitHubUpdater.checkForUpdate()) {
                is UpdateCheckResult.UpdateAvailable -> {
                    _uiState.update {
                        it.copy(
                            isCheckingUpdates = false,
                            availableUpdate = result.update,
                            showUpdateDialog = !silentIfUpToDate,
                            updateStatusMessage = "Update v${result.update.versionName} available!"
                        )
                    }
                    if (silentIfUpToDate) {
                        _events.tryEmit(UiEvent.ShowMessage("Local Share v${result.update.versionName} is available"))
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    _uiState.update {
                        it.copy(
                            isCheckingUpdates = false,
                            availableUpdate = null,
                            updateStatusMessage = "You're up to date (v${result.currentVersion})"
                        )
                    }
                    if (!silentIfUpToDate) {
                        _events.tryEmit(UiEvent.ShowMessage("Local Share v${result.currentVersion} is up to date"))
                    }
                }
                is UpdateCheckResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isCheckingUpdates = false,
                            updateStatusMessage = result.message
                        )
                    }
                    if (!silentIfUpToDate) {
                        _events.tryEmit(UiEvent.ShowMessage("Update check failed: ${result.message}"))
                    }
                }
            }
        }
    }

    fun openUpdateDialog() {
        if (_uiState.value.availableUpdate != null) {
            _uiState.update { it.copy(showUpdateDialog = true) }
        } else {
            checkForUpdates(silentIfUpToDate = false)
        }
    }

    fun dismissUpdateDialog() {
        if (!_uiState.value.isDownloadingUpdate) {
            _uiState.update { it.copy(showUpdateDialog = false) }
        }
    }

    fun downloadAndInstallUpdate() {
        val update = _uiState.value.availableUpdate ?: return
        if (_uiState.value.isDownloadingUpdate) return

        _uiState.update {
            it.copy(
                isDownloadingUpdate = true,
                updateDownloadFraction = 0f,
                updateDownloadDetail = "Starting download..."
            )
        }

        viewModelScope.launch {
            val result = GitHubUpdater.downloadUpdateApk(context, update) { downloaded, total ->
                val fraction = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                val detail = if (total > 0L) {
                    "${NetworkUtils.formatBytes(downloaded)} / ${NetworkUtils.formatBytes(total)}"
                } else {
                    NetworkUtils.formatBytes(downloaded)
                }
                _uiState.update {
                    it.copy(
                        updateDownloadFraction = fraction,
                        updateDownloadDetail = detail
                    )
                }
            }

            result.fold(
                onSuccess = { apkFile ->
                    _uiState.update {
                        it.copy(
                            isDownloadingUpdate = false,
                            showUpdateDialog = false,
                            updateStatusMessage = "Downloaded v${update.versionName}. Installing..."
                        )
                    }
                    withContext(Dispatchers.Main) {
                        installApk(apkFile)
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isDownloadingUpdate = false,
                            updateStatusMessage = "Download failed: ${error.message}"
                        )
                    }
                    _events.tryEmit(UiEvent.ShowMessage("Update download failed: ${error.message}"))
                }
            )
        }
    }

    fun getReceivedFolderPath(): String = fileRepo.getReceivedDir().absolutePath
}
