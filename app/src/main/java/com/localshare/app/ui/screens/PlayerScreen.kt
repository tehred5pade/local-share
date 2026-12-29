package com.localshare.app.ui.screens

import android.app.Activity
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.localshare.app.data.MediaMode
import com.localshare.app.data.MediaPlaybackRequest
import com.localshare.app.ui.components.FocusableButton
import com.localshare.app.ui.components.FocusableCard
import com.localshare.app.ui.components.FocusableOutlinedButton
import com.localshare.app.ui.theme.LocalShareColors
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    request: MediaPlaybackRequest,
    isTv: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity

    BackHandler(onBack = onClose)

    // Keep screen awake during media playback
    DisposableEffect(Unit) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val exoPlayer = remember(request) {
        ExoPlayer.Builder(context).build().apply {
            val items = request.files.map { MediaItem.fromUri(Uri.fromFile(it)) }
            setMediaItems(items, request.startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)), 0L)
            prepare()
            playWhenReady = true
        }
    }

    var currentIndex by remember { mutableIntStateOf(request.startIndex) }
    var isPlaying by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var repeatMode by remember { mutableIntStateOf(Player.REPEAT_MODE_OFF) }
    var speedIndex by remember { mutableIntStateOf(1) }
    val speeds = remember { listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentIndex = exoPlayer.currentMediaItemIndex
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(exoPlayer) {
        while (true) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            currentIndex = exoPlayer.currentMediaItemIndex.coerceIn(0, (request.files.size - 1).coerceAtLeast(0))
            delay(400L)
        }
    }

    val currentFile = request.files.getOrNull(currentIndex) ?: request.files.first()

    if (request.mode == MediaMode.VIDEO) {
        VideoPlayerOverlay(
            exoPlayer = exoPlayer,
            currentFile = currentFile,
            hasMultiple = request.files.size > 1,
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
            speed = speeds[speedIndex],
            resizeMode = resizeMode,
            isTv = isTv,
            onTogglePlay = {
                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
            },
            onSeekDelta = { delta ->
                val target = (exoPlayer.currentPosition + delta).coerceIn(0L, exoPlayer.duration.coerceAtLeast(0L))
                exoPlayer.seekTo(target)
            },
            onSeekTo = { pos -> exoPlayer.seekTo(pos) },
            onPrev = { if (exoPlayer.hasPreviousMediaItem()) exoPlayer.seekToPreviousMediaItem() },
            onNext = { if (exoPlayer.hasNextMediaItem()) exoPlayer.seekToNextMediaItem() },
            onCycleSpeed = {
                speedIndex = (speedIndex + 1) % speeds.size
                exoPlayer.playbackParameters = PlaybackParameters(speeds[speedIndex])
            },
            onCycleResize = {
                resizeMode = when (resizeMode) {
                    AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            },
            onClose = onClose
        )
    } else {
        AudioPlayerOverlay(
            files = request.files,
            currentIndex = currentIndex,
            currentFile = currentFile,
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
            repeatMode = repeatMode,
            isTv = isTv,
            onTogglePlay = {
                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
            },
            onSeekDelta = { delta ->
                val target = (exoPlayer.currentPosition + delta).coerceIn(0L, exoPlayer.duration.coerceAtLeast(0L))
                exoPlayer.seekTo(target)
            },
            onSeekTo = { pos -> exoPlayer.seekTo(pos) },
            onPrev = { if (exoPlayer.hasPreviousMediaItem()) exoPlayer.seekToPreviousMediaItem() },
            onNext = { if (exoPlayer.hasNextMediaItem()) exoPlayer.seekToNextMediaItem() },
            onSelectTrack = { idx ->
                exoPlayer.seekTo(idx, 0L)
                exoPlayer.play()
            },
            onToggleRepeat = {
                repeatMode = when (repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
                exoPlayer.repeatMode = repeatMode
            },
            onClose = onClose
        )
    }
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VideoPlayerOverlay(
    exoPlayer: ExoPlayer,
    currentFile: File,
    hasMultiple: Boolean,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    speed: Float,
    resizeMode: Int,
    isTv: Boolean,
    onTogglePlay: () -> Unit,
    onSeekDelta: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onCycleSpeed: () -> Unit,
    onCycleResize: () -> Unit,
    onClose: () -> Unit
) {
    var showControls by remember { mutableStateOf(true) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(showControls, isPlaying) {
        if (showControls && isPlaying && !isTv) {
            delay(5_000L)
            showControls = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    when (event.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                            onTogglePlay()
                            showControls = true
                            true
                        }
                        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                            onSeekDelta(10_000L)
                            showControls = true
                            true
                        }
                        KeyEvent.KEYCODE_MEDIA_REWIND -> {
                            onSeekDelta(-10_000L)
                            showControls = true
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                            showControls = true
                            false
                        }
                        else -> false
                    }
                } else false
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    this.resizeMode = resizeMode
                    setOnClickListener { showControls = !showControls }
                }
            },
            update = { view ->
                view.resizeMode = resizeMode
            },
            modifier = Modifier.fillMaxSize()
        )

        if (showControls) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent)
                        )
                    )
                    .padding(horizontal = 20.dp, vertical = 16.dp),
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
                        onClick = onClose
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = currentFile.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FocusableOutlinedButton(
                        text = "${speed}x",
                        icon = Icons.Default.Speed,
                        onClick = onCycleSpeed
                    )
                    val modeName = when (resizeMode) {
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
                        AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Fill"
                        else -> "Fit"
                    }
                    FocusableOutlinedButton(
                        text = modeName,
                        icon = Icons.Default.AspectRatio,
                        onClick = onCycleResize
                    )
                }
            }

            // Bottom transport controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                        )
                    )
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val safeDuration = durationMs.coerceAtLeast(1L)
                var sliderPos by remember(positionMs) {
                    mutableFloatStateOf(positionMs.toFloat() / safeDuration.toFloat())
                }

                Slider(
                    value = sliderPos.coerceIn(0f, 1f),
                    onValueChange = { frac ->
                        sliderPos = frac
                        onSeekTo((frac * safeDuration).toLong())
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = LocalShareColors.TealAccent,
                        activeTrackColor = LocalShareColors.TealAccent,
                        inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                    )
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(formatDuration(positionMs), color = Color.White, style = MaterialTheme.typography.labelLarge)
                    Text(formatDuration(durationMs), color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelLarge)
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (hasMultiple) {
                        FocusableOutlinedButton(
                            text = "Prev",
                            icon = Icons.Default.SkipPrevious,
                            onClick = onPrev
                        )
                    }
                    FocusableOutlinedButton(
                        text = "-10s",
                        icon = Icons.Default.Replay10,
                        onClick = { onSeekDelta(-10_000L) }
                    )
                    FocusableButton(
                        text = if (isPlaying) "Pause" else "Play",
                        icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        onClick = onTogglePlay
                    )
                    FocusableOutlinedButton(
                        text = "+10s",
                        icon = Icons.Default.Forward10,
                        onClick = { onSeekDelta(10_000L) }
                    )
                    if (hasMultiple) {
                        FocusableOutlinedButton(
                            text = "Next",
                            icon = Icons.Default.SkipNext,
                            onClick = onNext
                        )
                    }
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AudioPlayerOverlay(
    files: List<File>,
    currentIndex: Int,
    currentFile: File,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    repeatMode: Int,
    isTv: Boolean,
    onTogglePlay: () -> Unit,
    onSeekDelta: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSelectTrack: (Int) -> Unit,
    onToggleRepeat: () -> Unit,
    onClose: () -> Unit
) {
    val metadata = remember(currentFile.absolutePath) {
        readAudioMetadata(currentFile)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LocalShareColors.Background)
            .padding(if (isTv) 28.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            FocusableOutlinedButton(
                text = "Back",
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                onClick = onClose
            )
            Text(
                text = "Audio Player",
                style = MaterialTheme.typography.titleLarge
            )
            val repeatLabel = when (repeatMode) {
                Player.REPEAT_MODE_ONE -> "Repeat 1"
                Player.REPEAT_MODE_ALL -> "Repeat All"
                else -> "Repeat Off"
            }
            FocusableOutlinedButton(
                text = repeatLabel,
                icon = if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                tint = if (repeatMode != Player.REPEAT_MODE_OFF) LocalShareColors.Purple else LocalShareColors.TextSecondary,
                onClick = onToggleRepeat
            )
        }

        // Now Playing Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(LocalShareColors.Surface)
                .border(1.dp, LocalShareColors.Purple.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(LocalShareColors.Purple.copy(alpha = 0.4f), LocalShareColors.TealAccent.copy(alpha = 0.3f))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.MusicNote,
                    contentDescription = null,
                    tint = LocalShareColors.TextPrimary,
                    modifier = Modifier.size(44.dp)
                )
            }

            Text(
                text = metadata.first,
                style = MaterialTheme.typography.headlineMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = metadata.second,
                style = MaterialTheme.typography.bodyLarge,
                color = LocalShareColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            val safeDuration = durationMs.coerceAtLeast(1L)
            Slider(
                value = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f),
                onValueChange = { frac -> onSeekTo((frac * safeDuration).toLong()) },
                colors = SliderDefaults.colors(
                    thumbColor = LocalShareColors.Purple,
                    activeTrackColor = LocalShareColors.Purple,
                    inactiveTrackColor = LocalShareColors.SurfaceElevated
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(formatDuration(positionMs), style = MaterialTheme.typography.labelLarge)
                Text(formatDuration(durationMs), style = MaterialTheme.typography.labelLarge, color = LocalShareColors.TextSecondary)
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (files.size > 1) {
                    FocusableOutlinedButton(text = "Prev", icon = Icons.Default.SkipPrevious, onClick = onPrev)
                }
                FocusableOutlinedButton(text = "-10s", icon = Icons.Default.Replay10, onClick = { onSeekDelta(-10_000L) })
                FocusableButton(
                    text = if (isPlaying) "Pause" else "Play",
                    icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    containerColor = LocalShareColors.Purple,
                    contentColor = Color(0xFF1E1038),
                    onClick = onTogglePlay
                )
                FocusableOutlinedButton(text = "+10s", icon = Icons.Default.Forward10, onClick = { onSeekDelta(10_000L) })
                if (files.size > 1) {
                    FocusableOutlinedButton(text = "Next", icon = Icons.Default.SkipNext, onClick = onNext)
                }
            }
        }

        // Folder Queue
        if (files.size > 1) {
            Text(
                text = "Folder Playlist (${files.size} tracks)",
                style = MaterialTheme.typography.titleMedium
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                itemsIndexed(files, key = { _, f -> f.absolutePath }) { index, track ->
                    val active = index == currentIndex
                    FocusableCard(
                        onClick = { onSelectTrack(index) },
                        containerColor = if (active) LocalShareColors.Purple.copy(alpha = 0.2f) else LocalShareColors.Surface,
                        borderColor = if (active) LocalShareColors.Purple else LocalShareColors.SurfaceBorder
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (active) Icons.Default.PlayArrow else Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = if (active) LocalShareColors.Purple else LocalShareColors.TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = track.nameWithoutExtension,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun readAudioMetadata(file: File): Pair<String, String> {
    val fallbackTitle = file.nameWithoutExtension
    val fallbackArtist = file.parentFile?.name ?: "Local Audio"
    return try {
        val retriever = MediaMetadataRetriever()
        retriever.setDataSource(file.absolutePath)
        val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            ?.takeIf { it.isNotBlank() } ?: fallbackTitle
        val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            ?.takeIf { it.isNotBlank() } ?: fallbackArtist
        retriever.release()
        title to artist
    } catch (_: Exception) {
        fallbackTitle to fallbackArtist
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
