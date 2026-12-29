package com.localshare.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.localshare.app.data.QuickFolder
import com.localshare.app.files.StoragePermissions
import com.localshare.app.ui.AppScreen
import com.localshare.app.ui.MainViewModel
import com.localshare.app.ui.UiEvent
import com.localshare.app.ui.components.ApkInspectorDialog
import com.localshare.app.ui.components.GitHubUpdateDialog
import com.localshare.app.ui.components.IncomingTransferDialog
import com.localshare.app.ui.components.ManualIpDialog
import com.localshare.app.ui.screens.FilesScreen
import com.localshare.app.ui.screens.HomeScreen
import com.localshare.app.ui.screens.PlayerScreen
import com.localshare.app.ui.screens.ReceiveWaitingScreen
import com.localshare.app.ui.screens.SendWaitingScreen
import com.localshare.app.ui.screens.SettingsScreen
import com.localshare.app.ui.theme.LocalShareTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val runtimePermissionsLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            viewModel.refreshPermissionsAndResume()
        }

    private val systemFilePickerLauncher =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) {
                viewModel.handleIncomingSharedUris(uris)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (!StoragePermissions.hasAllFilesAccess(this)) {
            runtimePermissionsLauncher.launch(StoragePermissions.runtimePermissionsToRequest())
        }

        handleShareIntent(intent)

        setContent {
            val state by viewModel.uiState.collectAsState()
            LocalShareTheme(isTv = state.isTv) {
                LocalShareRoot(
                    viewModel = viewModel,
                    onRequestAllFilesAccess = { launchAllFilesAccessSettings() },
                    onRequestInstallPermission = { launchInstallUnknownAppsSettings() },
                    onOpenSystemPicker = { systemFilePickerLauncher.launch(arrayOf("*/*")) }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissionsAndResume()
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent == null) return
        val uris = mutableListOf<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (uri != null) uris.add(uri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                if (list != null) uris.addAll(list)
            }
        }
        if (uris.isNotEmpty()) {
            viewModel.handleIncomingSharedUris(uris)
        }
    }

    private fun launchAllFilesAccessSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { startActivity(StoragePermissions.buildAllFilesAccessIntent(this)) }
        } else {
            runtimePermissionsLauncher.launch(StoragePermissions.runtimePermissionsToRequest())
        }
    }

    private fun launchInstallUnknownAppsSettings() {
        runCatching { startActivity(StoragePermissions.buildInstallPermissionIntent(this)) }
    }
}

@Composable
private fun LocalShareRoot(
    viewModel: MainViewModel,
    onRequestAllFilesAccess: () -> Unit,
    onRequestInstallPermission: () -> Unit,
    onOpenSystemPicker: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.ShowMessage -> snackbarHostState.showSnackbar(event.text)
                UiEvent.RequestAllFilesAccess -> onRequestAllFilesAccess()
                UiEvent.RequestInstallPermission -> onRequestInstallPermission()
            }
        }
    }

    // TV remote Back & phone system Back navigation
    BackHandler(enabled = state.screen != AppScreen.HOME || state.activeMedia != null) {
        viewModel.navigateBackFromCurrentScreen()
    }

    // Full-screen Video or Audio Player overlay when media is playing
    if (state.activeMedia != null) {
        PlayerScreen(
            request = state.activeMedia!!,
            isTv = state.isTv,
            onClose = { viewModel.closeMediaPlayer() }
        )
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (state.screen) {
                AppScreen.HOME -> HomeScreen(
                    state = state,
                    onClickReceive = { viewModel.openReceiveWindow() },
                    onClickSend = { viewModel.openSendFileBrowser() },
                    onOpenFiles = { viewModel.openFilesLibrary(QuickFolder.RECEIVED) },
                    onOpenSettings = { viewModel.openSettings() },
                    onOpenUpdateDialog = { viewModel.openUpdateDialog() }
                )

                AppScreen.RECEIVE_WAITING -> ReceiveWaitingScreen(
                    state = state,
                    onBack = { viewModel.goHome() },
                    onPullFromPeer = { peer -> viewModel.pullFromPeer(peer) },
                    onCancelTransfer = { viewModel.cancelActiveTransfer() },
                    onReceiveAnother = { viewModel.resetForAnotherReceive() },
                    onInstallApk = { apk -> viewModel.installApk(apk) },
                    onPlayVideo = { video -> viewModel.playVideo(video) },
                    onPlayAudio = { audio -> viewModel.playAudio(audio) },
                    onOpenReceivedFiles = { viewModel.openFilesLibrary(QuickFolder.RECEIVED) },
                    onConnectManualIp = { viewModel.setShowManualIpDialog(true) }
                )

                AppScreen.SEND_PICKER -> FilesScreen(
                    state = state,
                    isSendPickerMode = true,
                    onBack = { viewModel.goHome() },
                    onSelectQuickFolder = { viewModel.loadQuickFolder(it) },
                    onNavigateUp = { viewModel.navigateUpDirectory() },
                    onRefresh = { viewModel.refreshCurrentFiles() },
                    onSearchChange = { viewModel.updateSearchQuery(it) },
                    onOpenItem = { viewModel.openDirectory(it.file) },
                    onToggleSelect = { viewModel.toggleSelectItem(it) },
                    onProceedSendSelected = { viewModel.proceedToSendSelectedFiles() },
                    onSendSingleOrFolder = { viewModel.proceedToSendFiles(it) },
                    onDeleteSelected = { viewModel.deleteSelectedFiles() },
                    onClearSelection = { viewModel.clearSelection() },
                    onRequestStoragePermission = { viewModel.requestAllFilesPermission() },
                    onOpenSystemPicker = onOpenSystemPicker
                )

                AppScreen.SEND_WAITING -> SendWaitingScreen(
                    state = state,
                    onBackToPicker = { viewModel.navigateBackFromCurrentScreen() },
                    onSendToPeer = { peer -> viewModel.sendStagedOfferToPeer(peer) },
                    onCancelTransfer = { viewModel.cancelActiveTransfer() },
                    onDone = { viewModel.goHome() },
                    onConnectManualIp = { viewModel.setShowManualIpDialog(true) }
                )

                AppScreen.FILES_BROWSE -> FilesScreen(
                    state = state,
                    isSendPickerMode = false,
                    onBack = { viewModel.goHome() },
                    onSelectQuickFolder = { viewModel.loadQuickFolder(it) },
                    onNavigateUp = { viewModel.navigateUpDirectory() },
                    onRefresh = { viewModel.refreshCurrentFiles() },
                    onSearchChange = { viewModel.updateSearchQuery(it) },
                    onOpenItem = { viewModel.openFileInBrowseMode(it) },
                    onToggleSelect = { viewModel.toggleSelectItem(it) },
                    onProceedSendSelected = { viewModel.proceedToSendSelectedFiles() },
                    onSendSingleOrFolder = { viewModel.proceedToSendFiles(it) },
                    onDeleteSelected = { viewModel.deleteSelectedFiles() },
                    onClearSelection = { viewModel.clearSelection() },
                    onRequestStoragePermission = { viewModel.requestAllFilesPermission() },
                    onOpenSystemPicker = onOpenSystemPicker
                )

                AppScreen.SETTINGS -> SettingsScreen(
                    state = state,
                    receivedPath = viewModel.getReceivedFolderPath(),
                    onBack = { viewModel.goHome() },
                    onSaveDeviceName = { viewModel.updateDeviceName(it) },
                    onToggleAutoAccept = { viewModel.setAutoAcceptInReceiveMode(it) },
                    onToggleAutoCheckUpdates = { viewModel.setAutoCheckUpdates(it) },
                    onRequestStoragePermission = { viewModel.requestAllFilesPermission() },
                    onRequestInstallPermission = { viewModel.requestInstallUnknownAppsPermission() },
                    onCheckForUpdates = { viewModel.checkForUpdates(silentIfUpToDate = false) },
                    onDownloadUpdate = { viewModel.downloadAndInstallUpdate() }
                )
            }
        }
    }

    // Active Modal Dialogs
    state.incomingPrompt?.let { prompt ->
        IncomingTransferDialog(
            prompt = prompt,
            onAccept = { viewModel.respondToIncomingTransfer(true) },
            onDecline = { viewModel.respondToIncomingTransfer(false) }
        )
    }

    if (state.showManualIpDialog) {
        ManualIpDialog(
            onConnect = { viewModel.connectManualIp(it) },
            onDismiss = { viewModel.setShowManualIpDialog(false) }
        )
    }

    state.inspectedApk?.let { apkInfo ->
        ApkInspectorDialog(
            apkInfo = apkInfo,
            onInstall = { viewModel.installApk(it) },
            onSend = { viewModel.proceedToSendFiles(listOf(it)) },
            onDismiss = { viewModel.dismissApkDialog() }
        )
    }

    if (state.showUpdateDialog && state.availableUpdate != null) {
        GitHubUpdateDialog(
            update = state.availableUpdate!!,
            isDownloading = state.isDownloadingUpdate,
            downloadFraction = state.updateDownloadFraction,
            downloadDetail = state.updateDownloadDetail,
            onDownloadAndInstall = { viewModel.downloadAndInstallUpdate() },
            onDismiss = { viewModel.dismissUpdateDialog() }
        )
    }
}
