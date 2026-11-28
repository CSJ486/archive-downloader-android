package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Stream
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.PreviewMedia
import com.example.util.ArchiveUrlParser
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Locale

@androidx.annotation.OptIn(UnstableApi::class)
private fun createRobustExoPlayer(context: Context): ExoPlayer {
    val renderersFactory = DefaultRenderersFactory(context.applicationContext).apply {
        setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
        setMediaCodecSelector(MediaCodecSelector.DEFAULT)
        setEnableDecoderFallback(true)
    }
    return ExoPlayer.Builder(context.applicationContext, renderersFactory).build()
}

@Composable
fun MediaPreviewContainer(
    preview: PreviewMedia?,
    identifier: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val thumbnailUrl = remember(identifier) {
        identifier.takeIf { it.isNotBlank() }?.let { ArchiveUrlParser.buildThumbnailUrl(it) }
    }

    AnimatedVisibility(visible = preview != null, modifier = modifier) {
        if (preview != null) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
                    .testTag("media_preview_container"),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header with close button
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            val icon = when (preview) {
                                is PreviewMedia.Audio -> Icons.Default.GraphicEq
                                is PreviewMedia.Video -> Icons.Default.Videocam
                                is PreviewMedia.Ebook -> Icons.AutoMirrored.Filled.MenuBook
                                is PreviewMedia.Image -> Icons.Default.Image
                            }
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Preview: ${preview.title}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("close_preview_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close preview",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Specific player body
                    when (preview) {
                        is PreviewMedia.Audio -> AudioInlinePlayer(
                            preview = preview,
                            thumbnailUrl = thumbnailUrl
                        )
                        is PreviewMedia.Video -> VideoStreamingPlayer(
                            preview = preview,
                            thumbnailUrl = thumbnailUrl
                        )
                        is PreviewMedia.Ebook -> EbookPreviewCard(
                            preview = preview,
                            identifier = identifier
                        )
                        is PreviewMedia.Image -> ImagePreviewCard(
                            preview = preview
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AudioInlinePlayer(
    preview: PreviewMedia.Audio,
    thumbnailUrl: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isPlaying by remember(preview.url) { mutableStateOf(false) }
    var isBuffering by remember(preview.url) { mutableStateOf(false) }
    var currentPositionMs by remember(preview.url) { mutableLongStateOf(0L) }
    var durationMs by remember(preview.url) {
        mutableLongStateOf(((preview.durationSeconds ?: 0.0) * 1000L).toLong().coerceAtLeast(0L))
    }
    var playbackError by remember(preview.url) { mutableStateOf<String?>(null) }

    val exoPlayer = remember(preview.url) {
        try {
            createRobustExoPlayer(context).apply {
                setMediaItem(MediaItem.fromUri(preview.url))
                prepare()
                playWhenReady = preview.autoPlay
            }
        } catch (e: Exception) {
            playbackError = e.localizedMessage ?: "Unable to initialize Media3 audio player"
            null
        }
    }

    DisposableEffect(exoPlayer) {
        val player = exoPlayer ?: return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (player.duration > 0L) {
                    durationMs = player.duration
                }
                if (playbackState == Player.STATE_ENDED) {
                    isPlaying = false
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w("AudioPlayer", "Playback error for ${preview.url}", error)
                isBuffering = false
                isPlaying = false
                playbackError = error.localizedMessage ?: "Unable to stream audio preview"
            }
        }
        player.addListener(listener)

        onDispose {
            player.removeListener(listener)
            player.stop()
            player.release()
        }
    }

    LaunchedEffect(exoPlayer, isPlaying) {
        val player = exoPlayer ?: return@LaunchedEffect
        if (!isPlaying) return@LaunchedEffect
        while (isActive) {
            currentPositionMs = player.currentPosition.coerceAtLeast(0L)
            if (player.duration > 0L) {
                durationMs = player.duration
            }
            delay(250L)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("audio_player_container")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!thumbnailUrl.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .testTag("audio_preview_thumbnail"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                        modifier = Modifier.size(20.dp)
                    )
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(thumbnailUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = "Thumbnail for ${preview.title}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Text(
                text = preview.fileName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Stream,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Media3 Stream",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (playbackError != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = playbackError ?: "Playback error",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        } else {
            Spacer(modifier = Modifier.height(6.dp))
            Media3PlaybackControls(
                tagPrefix = "audio",
                isPlaying = isPlaying,
                isBuffering = isBuffering,
                currentPositionMs = currentPositionMs,
                durationMs = durationMs,
                onPlayPause = {
                    val player = exoPlayer ?: return@Media3PlaybackControls
                    if (player.isPlaying) {
                        player.pause()
                    } else {
                        if (player.playbackState == Player.STATE_ENDED) {
                            player.seekTo(0L)
                        }
                        player.play()
                    }
                },
                onSeekTo = { targetMs ->
                    exoPlayer?.seekTo(targetMs)
                    currentPositionMs = targetMs
                },
                onRewind10s = {
                    val player = exoPlayer ?: return@Media3PlaybackControls
                    val newPos = (player.currentPosition - 10_000L).coerceAtLeast(0L)
                    player.seekTo(newPos)
                    currentPositionMs = newPos
                },
                onForward10s = {
                    val player = exoPlayer ?: return@Media3PlaybackControls
                    val maxPos = if (durationMs > 0L) durationMs else Long.MAX_VALUE
                    val newPos = (player.currentPosition + 10_000L).coerceAtMost(maxPos)
                    player.seekTo(newPos)
                    currentPositionMs = newPos
                }
            )
        }
    }
}

@Composable
fun VideoStreamingPlayer(
    preview: PreviewMedia.Video,
    thumbnailUrl: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isPlaying by remember(preview.url) { mutableStateOf(false) }
    var isBuffering by remember(preview.url) { mutableStateOf(false) }
    var currentPositionMs by remember(preview.url) { mutableLongStateOf(0L) }
    var durationMs by remember(preview.url) { mutableLongStateOf(0L) }
    var playbackError by remember(preview.url) { mutableStateOf<String?>(null) }

    val exoPlayer = remember(preview.url) {
        try {
            createRobustExoPlayer(context).apply {
                setMediaItem(MediaItem.fromUri(preview.url))
                prepare()
                playWhenReady = preview.autoPlay
            }
        } catch (e: Exception) {
            playbackError = e.localizedMessage ?: "Unable to initialize Media3 video player"
            null
        }
    }

    DisposableEffect(exoPlayer) {
        val player = exoPlayer ?: return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (player.duration > 0L) {
                    durationMs = player.duration
                }
                if (playbackState == Player.STATE_ENDED) {
                    isPlaying = false
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w("VideoPlayer", "Playback error for ${preview.url}", error)
                isBuffering = false
                isPlaying = false
                playbackError = error.localizedMessage ?: "Unable to stream video preview"
            }
        }
        player.addListener(listener)

        onDispose {
            player.removeListener(listener)
            player.stop()
            player.release()
        }
    }

    LaunchedEffect(exoPlayer, isPlaying) {
        val player = exoPlayer ?: return@LaunchedEffect
        if (!isPlaying) return@LaunchedEffect
        while (isActive) {
            currentPositionMs = player.currentPosition.coerceAtLeast(0L)
            if (player.duration > 0L) {
                durationMs = player.duration
            }
            delay(250L)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("video_player_container")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color.Black)
                .testTag("video_player_box"),
            contentAlignment = Alignment.Center
        ) {
            if (playbackError != null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = "Video preview unavailable: $playbackError",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White
                    )
                }
            } else if (exoPlayer != null) {
                if (!thumbnailUrl.isNullOrBlank() && !isPlaying) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(thumbnailUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = "Thumbnail for ${preview.title}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("video_preview_thumbnail")
                    )
                }
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = false
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    update = { playerView ->
                        if (playerView.player != exoPlayer) {
                            playerView.player = exoPlayer
                        }
                    },
                    onRelease = { playerView ->
                        playerView.player = null
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        if (playbackError == null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(
                    text = preview.fileName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Media3PlaybackControls(
                    tagPrefix = "video",
                    isPlaying = isPlaying,
                    isBuffering = isBuffering,
                    currentPositionMs = currentPositionMs,
                    durationMs = durationMs,
                    onPlayPause = {
                        val player = exoPlayer ?: return@Media3PlaybackControls
                        if (player.isPlaying) {
                            player.pause()
                        } else {
                            if (player.playbackState == Player.STATE_ENDED) {
                                player.seekTo(0L)
                            }
                            player.play()
                        }
                    },
                    onSeekTo = { targetMs ->
                        exoPlayer?.seekTo(targetMs)
                        currentPositionMs = targetMs
                    },
                    onRewind10s = {
                        val player = exoPlayer ?: return@Media3PlaybackControls
                        val newPos = (player.currentPosition - 10_000L).coerceAtLeast(0L)
                        player.seekTo(newPos)
                        currentPositionMs = newPos
                    },
                    onForward10s = {
                        val player = exoPlayer ?: return@Media3PlaybackControls
                        val maxPos = if (durationMs > 0L) durationMs else Long.MAX_VALUE
                        val newPos = (player.currentPosition + 10_000L).coerceAtMost(maxPos)
                        player.seekTo(newPos)
                        currentPositionMs = newPos
                    }
                )
            }
        }
    }
}

@Composable
fun Media3PlaybackControls(
    tagPrefix: String,
    isPlaying: Boolean,
    isBuffering: Boolean,
    currentPositionMs: Long,
    durationMs: Long,
    onPlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onRewind10s: () -> Unit,
    onForward10s: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isUserSeeking by remember { mutableStateOf(false) }
    var seekSliderPosition by remember { mutableFloatStateOf(0f) }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val sliderValue = if (isUserSeeking) {
        seekSliderPosition
    } else {
        (currentPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Slider(
            value = sliderValue,
            onValueChange = {
                isUserSeeking = true
                seekSliderPosition = it
            },
            onValueChangeFinished = {
                isUserSeeking = false
                if (durationMs > 0L) {
                    val targetMs = (seekSliderPosition * durationMs).toLong()
                    onSeekTo(targetMs)
                }
            },
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("${tagPrefix}_seek_slider")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatDuration(currentPositionMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
            Text(
                text = if (durationMs > 0L) formatDuration(durationMs) else "--:--",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onRewind10s,
                modifier = Modifier.testTag("${tagPrefix}_rewind_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Replay10,
                    contentDescription = "Rewind 10 seconds",
                    modifier = Modifier.size(26.dp)
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            FilledIconButton(
                onClick = onPlayPause,
                modifier = Modifier
                    .size(52.dp)
                    .testTag("${tagPrefix}_play_pause_button"),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                )
            ) {
                if (isBuffering) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        modifier = Modifier.size(28.dp),
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.width(16.dp))

            IconButton(
                onClick = onForward10s,
                modifier = Modifier.testTag("${tagPrefix}_forward_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Forward10,
                    contentDescription = "Forward 10 seconds",
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    }
}

@Composable
fun EbookPreviewCard(
    preview: PreviewMedia.Ebook,
    identifier: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val readerUrl = remember(identifier) {
        "https://archive.org/stream/$identifier#page/n0/mode/2up"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "E-Book Document: ${preview.fileName}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Open this publication inside the Archive.org online book reader with double-page flip mode.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(12.dp))

        Button(
            onClick = {
                try {
                    val customTabsIntent = CustomTabsIntent.Builder()
                        .setShowTitle(true)
                        .build()
                    customTabsIntent.launchUrl(context, Uri.parse(readerUrl))
                } catch (e: Exception) {
                    try {
                        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(readerUrl))
                        context.startActivity(browserIntent)
                    } catch (e2: Exception) {
                        Log.e("EbookPreview", "Failed to launch reader URL", e2)
                    }
                }
            },
            modifier = Modifier.testTag("open_web_reader_button"),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Launch Online Book Reader")
        }
    }
}

@Composable
fun ImagePreviewCard(
    preview: PreviewMedia.Image,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("image_preview_container"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Image,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(36.dp)
            )
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(preview.url)
                    .crossfade(true)
                    .build(),
                contentDescription = "Image preview for ${preview.title}",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("image_preview_async_image")
            )
        }

        Text(
            text = preview.fileName,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    val hours = minutes / 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes % 60, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
