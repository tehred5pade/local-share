package com.localshare.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.localshare.app.data.QuickFolder
import com.localshare.app.files.StoragePermissions
import com.localshare.app.ui.AppTab
import com.localshare.app.ui.MainViewModel
import com.localshare.app.ui.UiEvent
import com.localshare.app.ui.components.ApkInspectorDialog
import com.localshare.app.ui.components.GitHubUpdateDialog
import com.localshare.app.ui.components.IncomingTransferDialog
import com.localshare.app.ui.components.ManualIpDialog
import com.localshare.app.ui.components.SelectTargetDeviceDialog
import com.localshare.app.ui.screens.FilesScreen
import com.localshare.app.ui.screens.PlayerScreen
import com.localshare.app.ui.screens.RadarScreen
import com.localshare.app.ui.screens.SettingsScreen
import com.localshare.app.ui.theme.LocalShareColors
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

        // Request baseline runtime media/storage/notification permissions on first launch
        if (!StoragePermissions.hasAllFilesAccess(this)) {
            runtimePermissionsLauncher.launch(StoragePermissions.runtimePermissionsToRequest())
        }

        handleShareIntent(intent)

        setContent {
            LocalShareTheme {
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
    val configuration = LocalConfiguration.current
    val useNavigationRail = state.isTv || configuration.screenWidthDp >= 640

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.ShowMessage -> snackbarHostState.showSnackbar(event.text)
                UiEvent.RequestAllFilesAccess -> onRequestAllFilesAccess()
                UiEvent.RequestInstallPermission -> onRequestInstallPermission()
            }
        }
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

    val tabIcons = mapOf(
        AppTab.RADAR to Icons.Default.WifiTethering,
        AppTab.FILES to Icons.Default.Folder,
        AppTab.SETTINGS to Icons.Default.Settings
    )

    Scaffold(
        containerColor = LocalShareColors.Background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (!useNavigationRail) {
                NavigationBar(
                    containerColor = LocalShareColors.Surface,
                    contentColor = LocalShareColors.TextPrimary
                ) {
                    AppTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = state.selectedTab == tab,
                            onClick = { viewModel.selectTab(tab) },
                            icon = { Icon(tabIcons.getValue(tab), contentDescription = tab.label) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = LocalShareColors.Background,
                                selectedTextColor = LocalShareColors.TealAccent,
                                indicatorColor = LocalShareColors.TealAccent,
                                unselectedIconColor = LocalShareColors.TextSecondary,
                                unselectedTextColor = LocalShareColors.TextSecondary
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (useNavigationRail) {
                NavigationRail(
                    containerColor = LocalShareColors.Surface,
                    contentColor = LocalShareColors.TextPrimary,
                    modifier = Modifier.fillMaxHeight()
                ) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "LS",
                        style = MaterialTheme.typography.titleLarge,
                        color = LocalShareColors.TealAccent,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )
                    AppTab.entries.forEach { tab ->
                        NavigationRailItem(
                            selected = state.selectedTab == tab,
                            onClick = { viewModel.selectTab(tab) },
                            icon = { Icon(tabIcons.getValue(tab), contentDescription = tab.label) },
                            label = { Text(tab.label) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = LocalShareColors.Background,
                                selectedTextColor = LocalShareColors.TealAccent,
                                indicatorColor = LocalShareColors.TealAccent,
                                unselectedIconColor = LocalShareColors.TextSecondary,
                                unselectedTextColor = LocalShareColors.TextSecondary
                            )
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(LocalShareColors.Background)
            ) {
                when (state.selectedTab) {
                    AppTab.RADAR -> RadarScreen(
                        state = state,
                        onToggleReceiveMode = { viewModel.toggleWaitingToReceive() },
                        onOpenFilesToSend = { viewModel.selectTab(AppTab.FILES) },
                        onClearStagedOffer = { viewModel.clearStagedOffer() },
                        onSendStagedToPeer = { peer ->
                            state.stagedOffer?.let { viewModel.sendOfferToPeer(peer, it) }
                        },
                        onPickFilesForPeer = { viewModel.selectTab(AppTab.FILES) },
                        onPullFromPeer = { peer -> viewModel.pullFromPeer(peer) },
                        onCancelTransfer = { viewModel.cancelActiveTransfer() },
                        onDismissTransfer = { viewModel.dismissTransferBanner() },
                        onInstallApk = { apk -> viewModel.installApk(apk) },
                        onPlayVideo = { video -> viewModel.playVideo(video) },
                        onPlayAudio = { audio -> viewModel.playAudio(audio) },
                        onOpenReceivedFolder = {
                            viewModel.loadQuickFolder(QuickFolder.RECEIVED)
                            viewModel.selectTab(AppTab.FILES)
                        },
                        onConnectManualIp = { viewModel.setShowManualIpDialog(true) },
                        onOpenUpdateDialog = { viewModel.openUpdateDialog() }
                    )

                    AppTab.FILES -> FilesScreen(
                        state = state,
                        onSelectQuickFolder = { viewModel.loadQuickFolder(it) },
                        onNavigateUp = { viewModel.navigateUpDirectory() },
                        onRefresh = { viewModel.refreshCurrentFiles() },
                        onSearchChange = { viewModel.updateSearchQuery(it) },
                        onOpenItem = { viewModel.openFileAction(it) },
                        onToggleSelect = { viewModel.toggleSelectPath(it.path) },
                        onSendFilesNow = { viewModel.prepareSendFiles(it) },
                        onStageFilesToSend = { viewModel.stageFilesForSending(it) },
                        onDeleteSelected = { viewModel.deleteSelectedFiles() },
                        onClearSelection = { viewModel.clearSelection() },
                        onRequestStoragePermission = { viewModel.requestAllFilesPermission() },
                        onOpenSystemPicker = onOpenSystemPicker
                    )

                    AppTab.SETTINGS -> SettingsScreen(
                        state = state,
                        receivedPath = viewModel.getReceivedFolderPath(),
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
    }

    // Active Modal Dialogs
    state.incomingPrompt?.let { prompt ->
        IncomingTransferDialog(
            prompt = prompt,
            onAccept = { viewModel.respondToIncomingTransfer(true) },
            onDecline = { viewModel.respondToIncomingTransfer(false) }
        )
    }

    state.pendingTargetSelectionOffer?.let { offer ->
        SelectTargetDeviceDialog(
            offer = offer,
            peers = state.peers,
            onSelectPeer = { peer -> viewModel.sendOfferToPeer(peer, offer) },
            onStageInstead = {
                val files = offer.files.mapNotNull { it.file }
                viewModel.dismissTargetSelection()
                if (files.isNotEmpty()) {
                    viewModel.stageFilesForSending(files)
                }
            },
            onDismiss = { viewModel.dismissTargetSelection() }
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
            onSend = { viewModel.prepareSendFiles(listOf(it)) },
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
