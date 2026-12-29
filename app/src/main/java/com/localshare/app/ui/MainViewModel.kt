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

enum class AppTab(val label: String) {
    RADAR("Share"),
    FILES("Files"),
    SETTINGS("Settings")
}

data class MainUiState(
    val selectedTab: AppTab = AppTab.RADAR,
    val isTv: Boolean = false,
    val deviceName: String = "",
    val deviceType: DeviceType = DeviceType.PHONE,
    val localIp: String? = null,
    val deviceMode: DeviceMode = DeviceMode.IDLE,
    val autoAcceptInReceiveMode: Boolean = true,
    val autoCheckUpdates: Boolean = true,
    val peers: List<PeerDevice> = emptyList(),
    val stagedOffer: StagedOffer? = null,
    val activeTransfer: ActiveTransferState? = null,
    val recentTransfers: List<CompletedTransferRecord> = emptyList(),
    val incomingPrompt: IncomingTransferPrompt? = null,
    val pendingTargetSelectionOffer: StagedOffer? = null,
    val showManualIpDialog: Boolean = false,
    // File browser
    val hasAllFilesAccess: Boolean = false,
    val hasMediaAccess: Boolean = false,
    val canInstallApks: Boolean = false,
    val activeQuickFolder: QuickFolder = QuickFolder.RECEIVED,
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
)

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
            isTv = isTv,
            deviceName = prefs.getDeviceName(),
            deviceType = deviceType,
            localIp = NetworkUtils.getLocalIpv4Address(),
            autoAcceptInReceiveMode = prefs.getAutoAcceptInReceiveMode(),
            autoCheckUpdates = prefs.getAutoCheckUpdates(),
            hasAllFilesAccess = StoragePermissions.hasAllFilesAccess(context),
            hasMediaAccess = StoragePermissions.hasMediaAccess(context),
            canInstallApks = StoragePermissions.canInstallPackages(context),
            currentDirectory = fileRepo.getReceivedDir()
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

        loadQuickFolder(QuickFolder.RECEIVED)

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
        val effectiveMode = when {
            state.activeTransfer != null && !state.activeTransfer.isComplete &&
                !state.activeTransfer.isCancelled && state.activeTransfer.errorMessage == null ->
                DeviceMode.TRANSFERRING
            else -> state.deviceMode
        }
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

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(selectedTab = tab) }
        if (tab == AppTab.FILES) {
            refreshCurrentFiles()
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
        refreshCurrentFiles()

        if (canInstall && pendingApk != null) {
            _uiState.update { it.copy(pendingApkAfterPermission = null) }
            installApk(pendingApk)
        }
    }

    // --- Device Modes & Discovery ---

    fun toggleWaitingToReceive() {
        _uiState.update { state ->
            val nextMode = if (state.deviceMode == DeviceMode.WAITING_TO_RECEIVE) {
                DeviceMode.IDLE
            } else {
                DeviceMode.WAITING_TO_RECEIVE
            }
            state.copy(
                deviceMode = nextMode,
                stagedOffer = if (nextMode == DeviceMode.WAITING_TO_RECEIVE) null else state.stagedOffer
            )
        }
        discoveryManager.sendImmediateBeacon()
    }

    fun clearStagedOffer() {
        _uiState.update { state ->
            state.copy(
                stagedOffer = null,
                deviceMode = if (state.deviceMode == DeviceMode.WAITING_TO_SEND) DeviceMode.IDLE else state.deviceMode
            )
        }
        discoveryManager.sendImmediateBeacon()
    }

    fun stageFilesForSending(files: List<File>) {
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
                    selectedPaths = emptySet(),
                    selectedTab = AppTab.RADAR
                )
            }
            discoveryManager.sendImmediateBeacon()
            _events.tryEmit(UiEvent.ShowMessage("Ready to send: ${offer.displayName}"))
        }
    }

    fun prepareSendFiles(files: List<File>) {
        if (files.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val offer = runCatching { TransferProtocol.buildStagedOffer(files) }.getOrNull()
            if (offer == null || offer.files.isEmpty()) {
                _events.tryEmit(UiEvent.ShowMessage("No readable files found in selection"))
                return@launch
            }
            _uiState.update {
                it.copy(
                    pendingTargetSelectionOffer = offer,
                    selectedPaths = emptySet()
                )
            }
        }
    }

    fun dismissTargetSelection() {
        _uiState.update { it.copy(pendingTargetSelectionOffer = null) }
    }

    fun handleIncomingSharedUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _events.tryEmit(UiEvent.ShowMessage("Preparing shared file(s)..."))
            val files = fileRepo.materializeUrisToCache(uris)
            if (files.isNotEmpty()) {
                stageFilesForSending(files)
            } else {
                _events.tryEmit(UiEvent.ShowMessage("Could not read shared item(s)"))
            }
        }
    }

    fun sendOfferToPeer(peer: PeerDevice, offer: StagedOffer) {
        _uiState.update { it.copy(pendingTargetSelectionOffer = null, selectedTab = AppTab.RADAR) }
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
        prompt.onRespond(accept)
    }

    fun cancelActiveTransfer() {
        transferServer.cancelActiveTransfer()
        transferClient.cancelActiveTransfer()
        TransferForegroundService.stop(context)
    }

    fun dismissTransferBanner() {
        _uiState.update { it.copy(activeTransfer = null) }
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
            detail = "${progress.currentFileName} (${NetworkUtils.formatSpeed(progress.bytesPerSecond)})",
            progressPercent = pct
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
                if (finalState.direction == TransferDirection.RECEIVING) {
                    refreshCurrentFiles()
                }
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
                selectedPaths = emptySet(),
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
                selectedPaths = emptySet(),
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

    fun toggleSelectPath(path: String) {
        _uiState.update { state ->
            val next = state.selectedPaths.toMutableSet()
            if (!next.add(path)) next.remove(path)
            state.copy(selectedPaths = next)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedPaths = emptySet()) }
    }

    fun getSelectedFiles(): List<File> {
        val paths = _uiState.value.selectedPaths
        return paths.map { File(it) }.filter { it.exists() }
    }

    fun deleteFileItem(file: File) {
        viewModelScope.launch {
            val deleted = fileRepo.deleteItem(file)
            if (deleted) {
                _events.tryEmit(UiEvent.ShowMessage("Deleted ${file.name}"))
                refreshCurrentFiles()
            } else {
                _events.tryEmit(UiEvent.ShowMessage("Could not delete ${file.name}"))
            }
        }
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

    fun openFileAction(item: FileItem) {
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
                    prepareSendFiles(listOf(item.file))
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
