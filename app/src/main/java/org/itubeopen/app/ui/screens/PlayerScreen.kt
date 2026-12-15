package org.itubeopen.app.ui.screens

import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import org.itubeopen.app.cache.ActiveCacheProgress
import org.itubeopen.app.data.media.MediaTrack
import org.itubeopen.app.data.media.StreamOption
import org.itubeopen.app.data.media.formatDuration
import org.itubeopen.app.data.media.formatDurationMs
import org.itubeopen.app.playback.PlaybackUiState
import org.itubeopen.app.playback.RepeatMode
import org.itubeopen.app.ui.components.FivePulseLoader
import org.itubeopen.app.ui.theme.ITubeColors

/**
 * Faithful dark-mode recreation of player_fragment.xml & row_nowplaying.xml from iTube 3.8.10.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    state: PlaybackUiState,
    player: ExoPlayer?,
    activeCacheProgress: ActiveCacheProgress?,
    cacheModeEnabled: Boolean,
    isCurrentFavorite: Boolean,
    bassLevel: Float,
    trebleLevel: Float,
    onToggleCacheMode: () -> Unit,
    onSelectQuality: (StreamOption) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleAutoplay: () -> Unit,
    onAddToPlaylist: (MediaTrack) -> Unit,
    onOpenSleepTimer: () -> Unit,
    onShare: (MediaTrack) -> Unit,
    onVolumeChange: (Int) -> Unit,
    onEqualizerChange: (Float, Float) -> Unit,
    onToggleFavorite: (MediaTrack) -> Unit,
    onAddMoreLikeCurrent: () -> Unit,
    onSelectQueueIndex: (Int) -> Unit
) {
    var showLyricsOverlay by remember { mutableStateOf(false) }
    var showEqualizerCard by remember { mutableStateOf(false) }
    var showHeartRelatedDialog by remember { mutableStateOf(false) }
    var showQualityMenu by remember { mutableStateOf(false) }
    var heartPulse by remember { mutableStateOf(false) }

    val heartScale by animateFloatAsState(
        targetValue = if (heartPulse) 1.3f else 1.0f,
        animationSpec = tween(durationMillis = 180),
        finishedListener = { heartPulse = false },
        label = "heart_beat"
    )

    val currentTrack = state.currentTrack

    if (showHeartRelatedDialog && currentTrack != null) {
        AlertDialog(
            onDismissRequest = { showHeartRelatedDialog = false },
            title = { Text("Add more songs like ${currentTrack.title}?", fontSize = 16.sp) },
            text = { Text("Append related songs to your current Now Playing playlist?") },
            confirmButton = {
                TextButton(onClick = {
                    showHeartRelatedDialog = false
                    onAddMoreLikeCurrent()
                }) { Text("Yes", color = ITubeColors.AppBlue) }
            },
            dismissButton = {
                TextButton(onClick = { showHeartRelatedDialog = false }) {
                    Text("No", color = ITubeColors.SecondaryText)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ITubeColors.PlayerBlack)
    ) {
        // 1. Video viewport (200dp height matching player_playlist_video_height)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .background(ITubeColors.PlayerBlack),
            contentAlignment = Alignment.Center
        ) {
            if (player != null && currentTrack != null) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            this.player = player
                        }
                    },
                    update = { view ->
                        if (view.player !== player) {
                            view.player = player
                        }
                    },
                    onRelease = { view ->
                        // Detach surface without releasing the service's ExoPlayer
                        view.player = null
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Instant YouTube / video thumbnail preview until the first decoded video frame renders
            // (and remains visible cleanly for audio-only streams or idle states)
            if (currentTrack != null && !state.hasRenderedVideoFrame) {
                if (currentTrack.thumbnailUrl.isNotBlank()) {
                    AsyncImage(
                        model = currentTrack.thumbnailUrl,
                        contentDescription = currentTrack.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    // Subtle scrim so the FivePulse loader remains crisp over bright thumbnails
                    if (state.isLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.35f))
                        )
                    }
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.25f),
                        modifier = Modifier.size(60.dp)
                    )
                }
            } else if (currentTrack == null) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.25f),
                    modifier = Modifier.size(60.dp)
                )
            }

            // Top-left quick controls: Quality Selector (144p..1080p+) & Cache Mode ON/OFF pill
            if (currentTrack != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        Box(
                            modifier = Modifier
                                .background(Color.Black.copy(alpha = 0.68f), RoundedCornerShape(4.dp))
                                .clickable(enabled = state.availableQualities.isNotEmpty()) {
                                    showQualityMenu = true
                                }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = if (state.availableQualities.isNotEmpty()) {
                                    "${state.activeQualityLabel} ▾"
                                } else {
                                    state.activeQualityLabel
                                },
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        DropdownMenu(
                            expanded = showQualityMenu,
                            onDismissRequest = { showQualityMenu = false }
                        ) {
                            state.availableQualities.forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (option.isMuxed) "${option.label} (Fast Cache)" else "${option.label} (HD Stream)",
                                            color = if (option.label == state.activeQualityLabel) ITubeColors.AppBlue else ITubeColors.PrimaryText,
                                            fontWeight = if (option.label == state.activeQualityLabel) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        showQualityMenu = false
                                        onSelectQuality(option)
                                    }
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.68f), RoundedCornerShape(4.dp))
                            .clickable(onClick = onToggleCacheMode)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = if (cacheModeEnabled) "Cache: ON" else "Stream Only",
                            color = if (cacheModeEnabled) ITubeColors.AppBlue else Color.LightGray,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // Live cache progress & speed badge in top-right corner of video preview
            if (currentTrack != null) {
                val badgeText = when {
                    currentTrack.isCached || state.isPlayingFromCache -> "Cached"
                    activeCacheProgress != null -> {
                        val pct = (activeCacheProgress.fraction * 100).toInt()
                        val mbps = activeCacheProgress.bytesPerSecond / (1024.0 * 1024.0)
                        if (mbps >= 0.1) String.format("Caching %d%% • %.1f MB/s", pct, mbps)
                        else "Caching $pct%"
                    }
                    else -> null
                }
                if (badgeText != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .background(Color.Black.copy(alpha = 0.68f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = badgeText,
                            color = if (badgeText == "Cached") ITubeColors.CachedRed else ITubeColors.AppBlue,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            if (state.isLoading) {
                FivePulseLoader(
                    color = if (state.isHdQuality) ITubeColors.HdProgressRed else ITubeColors.AppBlue,
                    barWidth = 7.dp,
                    maxHeight = 42.dp,
                    spacing = 4.dp
                )
            }

            if (state.errorMessage != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.78f))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = state.errorMessage,
                        color = Color(0xFFFF8A80),
                        fontSize = 12.sp,
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 2. Seek bar row (00:21 | blue progress + orange buffer + white thumb | 03:47)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .background(ITubeColors.PlayerBlack)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatDurationMs(state.positionMs),
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Light
            )
            ITubeSeekBar(
                positionMs = state.positionMs,
                bufferedMs = state.bufferedPositionMs,
                durationMs = state.durationMs,
                onSeekTo = onSeekTo,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
            )
            Text(
                text = formatDurationMs(state.durationMs),
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Light
            )
        }

        // 3. Transport controls row (60dp black): Repeat | Prev | Play/Pause | Next | Shuffle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .background(ITubeColors.PlayerBlack),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            IconButton(onClick = onCycleRepeat) {
                Icon(
                    imageVector = if (state.repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = "Repeat",
                    tint = if (state.repeatMode != RepeatMode.OFF) ITubeColors.AppBlue else Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
            IconButton(onClick = onPrev) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "Previous",
                    tint = Color.White,
                    modifier = Modifier.size(34.dp)
                )
            }
            IconButton(onClick = onTogglePlayPause) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (state.isPlaying) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(40.dp)
                )
            }
            IconButton(onClick = onNext) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next",
                    tint = Color.White,
                    modifier = Modifier.size(34.dp)
                )
            }
            IconButton(onClick = onToggleShuffle) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = "Shuffle",
                    tint = if (state.shuffleEnabled) ITubeColors.AppBlue else Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        // 4. Extra controls bar (42dp, #424242): (+) | Lyrics | Sleep | Share | Vol% | Heart | autoplay
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .background(ITubeColors.PlayerControlRowBg)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = { currentTrack?.let(onAddToPlaylist) },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.AddCircleOutline,
                    contentDescription = "Add to playlist",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }

            IconButton(
                onClick = {
                    showLyricsOverlay = !showLyricsOverlay
                    if (showLyricsOverlay) showEqualizerCard = false
                },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lyrics,
                    contentDescription = "Lyrics",
                    tint = if (showLyricsOverlay) ITubeColors.AppBlue else Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }

            Box(
                modifier = Modifier
                    .clickable(onClick = onOpenSleepTimer)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                if (state.sleepTimerRemainingSeconds > 0L) {
                    Text(
                        text = formatDuration(state.sleepTimerRemainingSeconds),
                        color = ITubeColors.AppBlue,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Alarm,
                        contentDescription = "Sleep Timer",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            IconButton(
                onClick = { currentTrack?.let(onShare) },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = "Share",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Volume % + mini bar -> toggles Bass/Treble Equalizer & Volume panel
            Column(
                modifier = Modifier
                    .width(50.dp)
                    .clickable {
                        showEqualizerCard = !showEqualizerCard
                        if (showEqualizerCard) showLyricsOverlay = false
                    }
                    .padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "${state.volumePercent}%",
                    color = if (showEqualizerCard) ITubeColors.AppBlue else Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Light
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.35f), RoundedCornerShape(2.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(state.volumePercent / 100f)
                            .height(3.dp)
                            .background(Color.White, RoundedCornerShape(2.dp))
                    )
                }
            }

            IconButton(
                onClick = {
                    currentTrack?.let {
                        heartPulse = true
                        onToggleFavorite(it)
                        if (state.relatedTracks.isNotEmpty()) {
                            showHeartRelatedDialog = true
                        }
                    }
                },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = if (isCurrentFavorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = "Favorite",
                    tint = if (isCurrentFavorite) ITubeColors.CachedRed else Color.White,
                    modifier = Modifier.size(22.dp).scale(heartScale)
                )
            }

            Text(
                text = "autoplay",
                color = if (state.autoplayEnabled) ITubeColors.AppBlue else Color.LightGray,
                fontSize = 13.sp,
                fontWeight = FontWeight.Light,
                modifier = Modifier
                    .clickable(onClick = onToggleAutoplay)
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            )
        }

        // 5. Queue / Up Next list + optional Lyrics or Bass/Treble Equalizer overlays
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(ITubeColors.PlayerListBg)
        ) {
            if (state.queue.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Select a track from Search, Music Stories, or History",
                        color = ITubeColors.PlayerUncachedText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Light,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(24.dp)
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(state.queue, key = { idx, t -> "${t.videoId}_$idx" }) { idx, track ->
                        val isActive = idx == state.currentIndex
                        val titleColor = when {
                            isActive && track.isCached -> ITubeColors.AppBlue
                            isActive -> ITubeColors.AppBlueNotCachedActive
                            track.isCached -> ITubeColors.PlayerCachedText
                            else -> ITubeColors.PlayerUncachedText
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isActive) ITubeColors.PlayerActiveRowBg else ITubeColors.PlayerListBg)
                                .clickable { onSelectQueueIndex(idx) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.size(40.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                AsyncImage(
                                    model = track.thumbnailUrl,
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .then(
                                            if (isActive) Modifier.border(1.5.dp, ITubeColors.AppBlue, CircleShape)
                                            else Modifier
                                        )
                                )
                                if (isActive && state.isPlaying) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.45f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        FivePulseLoader(
                                            color = ITubeColors.AppBlue,
                                            barWidth = 2.5.dp,
                                            maxHeight = 16.dp,
                                            spacing = 1.5.dp
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Text(
                                text = track.title,
                                color = titleColor,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Light,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .then(if (isActive) Modifier.basicMarquee() else Modifier)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = formatDuration(track.durationSeconds),
                                color = if (isActive) titleColor else ITubeColors.PlayerUncachedText,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Light
                            )
                        }
                        HorizontalDivider(color = ITubeColors.PlayerDivider, thickness = 0.5.dp)
                    }
                }
            }

            // Equalizer & Volume Card (matches player_equalizer_layout in player_fragment.xml)
            if (showEqualizerCard) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xE6222222)),
                    shape = RoundedCornerShape(7.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                        .align(Alignment.TopCenter)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Volume (${state.volumePercent}%)", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Light)
                        Slider(
                            value = state.volumePercent / 100f,
                            onValueChange = { onVolumeChange((it * 100).toInt()) },
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = ITubeColors.AppBlue
                            )
                        )
                        Text("Bass", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Light)
                        Slider(
                            value = bassLevel,
                            onValueChange = { onEqualizerChange(it, trebleLevel) },
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = ITubeColors.AppBlue
                            )
                        )
                        Text("Treble", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Light)
                        Slider(
                            value = trebleLevel,
                            onValueChange = { onEqualizerChange(bassLevel, it) },
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = ITubeColors.AppBlue
                            )
                        )
                    }
                }
            }

            // Lyrics Overlay (matches player_lyrics_layout)
            if (showLyricsOverlay) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xE6141414))
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = currentTrack?.title ?: "No Track Playing",
                            color = ITubeColors.AppBlue,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = currentTrack?.author.orEmpty(),
                            color = Color.LightGray,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = if (state.isPlayingFromCache) {
                                "Playing from persistent local cache (offline-ready).\nTap the Lyrics icon again to return to queue."
                            } else {
                                "Streaming & caching locally when Cache Mode is enabled.\nTap the Lyrics icon again to return to queue."
                            },
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            fontWeight = FontWeight.Light
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ITubeSeekBar(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var draggingFraction by remember { mutableFloatStateOf(-1f) }
    val safeDuration = durationMs.coerceAtLeast(1L)
    val playedFraction = if (draggingFraction >= 0f) {
        draggingFraction
    } else {
        (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    }
    val bufferedFraction = (bufferedMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .height(24.dp)
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onSeekTo((frac * safeDuration).toLong())
                }
            }
            .pointerInput(durationMs) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (draggingFraction >= 0f) {
                            onSeekTo((draggingFraction * safeDuration).toLong())
                            draggingFraction = -1f
                        }
                    },
                    onDragCancel = { draggingFraction = -1f },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        draggingFraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(16.dp)) {
            val cy = size.height / 2f
            val stroke = 3.dp.toPx()
            // Background track (#272727)
            drawLine(
                color = Color.White.copy(alpha = 0.85f),
                start = Offset(0f, cy),
                end = Offset(size.width, cy),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
            // Secondary buffered progress (#FB7537 orange)
            if (bufferedFraction > 0f) {
                drawLine(
                    color = ITubeColors.SeekbarBuffered,
                    start = Offset(0f, cy),
                    end = Offset(size.width * bufferedFraction, cy),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            }
            // Primary elapsed progress (#007AFF blue)
            if (playedFraction > 0f) {
                drawLine(
                    color = ITubeColors.AppBlue,
                    start = Offset(0f, cy),
                    end = Offset(size.width * playedFraction, cy),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            }
            // White circular thumb
            drawCircle(
                color = Color.White,
                radius = 7.dp.toPx(),
                center = Offset(size.width * playedFraction, cy)
            )
        }
    }
}
