package org.itubeopen.app.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.itubeopen.app.cache.ITubeCacheManager
import org.itubeopen.app.data.db.ITubeDao
import org.itubeopen.app.data.media.MediaTrack
import org.itubeopen.app.data.media.NewPipeMediaProvider
import org.itubeopen.app.data.media.StreamOption
import org.itubeopen.app.data.prefs.ITubeSettings
import org.itubeopen.app.data.prefs.VideoQuality

enum class RepeatMode {
    OFF, ALL, ONE
}

data class PlaybackUiState(
    val queue: List<MediaTrack> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val hasRenderedVideoFrame: Boolean = false,
    val isHdQuality: Boolean = false,
    val isPlayingFromCache: Boolean = false,
    val activeQualityLabel: String = "360p",
    val availableQualities: List<StreamOption> = emptyList(),
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffleEnabled: Boolean = false,
    val autoplayEnabled: Boolean = true,
    val volumePercent: Int = 100,
    val sleepTimerRemainingSeconds: Long = 0L,
    val errorMessage: String? = null,
    val toastMessage: String? = null,
    val relatedTracks: List<MediaTrack> = emptyList()
) {
    val currentTrack: MediaTrack?
        get() = queue.getOrNull(currentIndex)
}

@OptIn(UnstableApi::class)
class PlaybackCoordinator(
    private val context: Context,
    private val dao: ITubeDao,
    private val settings: ITubeSettings,
    private val cacheManager: ITubeCacheManager,
    private val mediaProvider: NewPipeMediaProvider,
    private val audioEffectsController: AudioEffectsController
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(
        PlaybackUiState(autoplayEnabled = settings.state.value.autoplayEnabled)
    )
    val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

    private val _playerFlow = MutableStateFlow<ExoPlayer?>(null)
    val playerFlow: StateFlow<ExoPlayer?> = _playerFlow.asStateFlow()

    private var mediaController: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var positionTickerJob: Job? = null
    private var resolveJob: Job? = null
    private var sleepTimerJob: Job? = null

    private val playerListener = object : Player.Listener {
        override fun onRenderedFirstFrame() {
            _uiState.update { it.copy(hasRenderedVideoFrame = true) }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> _uiState.update { it.copy(isLoading = true) }
                Player.STATE_READY -> {
                    val p = _playerFlow.value
                    val resolvedDurMs = p?.duration?.coerceAtLeast(0L) ?: 0L
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            durationMs = if (resolvedDurMs > 0L) resolvedDurMs else it.durationMs,
                            errorMessage = null
                        )
                    }
                    val activeTrack = _uiState.value.currentTrack
                    if (activeTrack != null && activeTrack.durationSeconds <= 0L && resolvedDurMs > 0L) {
                        scope.launch(Dispatchers.IO) {
                            dao.updateVideoMetadata(
                                videoId = activeTrack.videoId,
                                title = activeTrack.title,
                                author = activeTrack.author,
                                thumbnailUrl = activeTrack.thumbnailUrl,
                                durationSeconds = resolvedDurMs / 1000L,
                                viewCount = activeTrack.viewCount
                            )
                        }
                    }
                }
                Player.STATE_ENDED -> {
                    handleTrackEnded()
                }
                Player.STATE_IDLE -> {
                    _uiState.update { it.copy(isLoading = false) }
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.e("ITubePlayer", "Playback error: ${error.errorCodeName}", error)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isPlaying = false,
                    errorMessage = error.cause?.localizedMessage ?: error.localizedMessage ?: "Playback failed"
                )
            }
        }
    }

    init {
        scope.launch {
            cacheManager.cacheEvents.collect { event ->
                _uiState.update { state ->
                    val updatedQueue = state.queue.map { track ->
                        if (track.videoId == event.videoId) track.copy(isCached = true) else track
                    }
                    state.copy(
                        queue = updatedQueue,
                        toastMessage = "Cache Complete"
                    )
                }
            }
        }
    }

    fun ensureServiceConnected() {
        if (mediaController != null || controllerFuture != null) return
        val token = SessionToken(context, ComponentName(context, ITubePlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener({
            try {
                mediaController = future.get()
            } catch (_: Exception) {
                controllerFuture = null
            }
        }, MoreExecutors.directExecutor())
    }

    fun attachServicePlayer(player: ExoPlayer) {
        _playerFlow.value?.removeListener(playerListener)
        _playerFlow.value = player
        player.addListener(playerListener)
        player.volume = _uiState.value.volumePercent / 100f
        startPositionTicker()
    }

    fun detachServicePlayer() {
        positionTickerJob?.cancel()
        _playerFlow.value?.removeListener(playerListener)
        _playerFlow.value = null
    }

    private fun startPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = scope.launch {
            while (isActive) {
                val p = _playerFlow.value
                if (p != null) {
                    val dur = p.duration.coerceAtLeast(0L)
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    val buf = p.bufferedPosition.coerceAtLeast(0L)
                    _uiState.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = if (dur > 0L) dur else it.durationMs,
                            bufferedPositionMs = buf
                        )
                    }
                }
                delay(500L)
            }
        }
    }

    fun playTracks(tracks: List<MediaTrack>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        ensureServiceConnected()
        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        val enriched = tracks.map { track ->
            val cachedKey = cacheManager.findFullyCachedKey(
                track.videoId,
                settings.state.value.preferredQuality.label
            )
            track.copy(isCached = cachedKey != null)
        }
        _uiState.update {
            it.copy(
                queue = enriched,
                currentIndex = safeIndex,
                errorMessage = null
            )
        }
        loadAndPlayIndex(safeIndex)
    }

    fun playSingleTrack(track: MediaTrack) {
        val currentQueue = _uiState.value.queue
        val existingIdx = currentQueue.indexOfFirst { it.videoId == track.videoId }
        if (existingIdx >= 0) {
            selectQueueIndex(existingIdx)
        } else {
            val newQueue = listOf(track) + currentQueue
            playTracks(newQueue, 0)
        }
    }

    fun selectQueueIndex(index: Int) {
        val q = _uiState.value.queue
        if (index !in q.indices) return
        ensureServiceConnected()
        _uiState.update { it.copy(currentIndex = index, errorMessage = null) }
        loadAndPlayIndex(index)
    }

    private fun loadAndPlayIndex(index: Int) {
        val track = _uiState.value.queue.getOrNull(index) ?: return
        resolveJob?.cancel()
        resolveJob = scope.launch {
            val prefs = settings.state.value
            val isHd = prefs.preferredQuality.maxHeight >= 720
            _uiState.update {
                it.copy(
                    isLoading = true,
                    hasRenderedVideoFrame = false,
                    isHdQuality = isHd,
                    positionMs = 0L,
                    bufferedPositionMs = 0L,
                    durationMs = track.durationSeconds * 1000L,
                    errorMessage = null
                )
            }

            // Record in History immediately
            dao.upsertAndMarkHistory(track.toEntity())

            // Wait briefly for MediaSessionService to bind ExoPlayer if just started
            var player = _playerFlow.value
            var waitCount = 0
            while (player == null && waitCount < 30) {
                delay(100L)
                player = _playerFlow.value
                waitCount++
            }
            if (player == null) {
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = "Playback service unavailable")
                }
                return@launch
            }

            // 0. Imported legacy local file (file://) — plays 100% offline directly
            if (track.sourceUrl.startsWith("file://")) {
                val mediaItem = buildMediaItem(
                    track = track,
                    uri = Uri.parse(track.sourceUrl),
                    cacheKey = "local:${track.videoId}"
                )
                val source = ProgressiveMediaSource.Factory(
                    DefaultDataSource.Factory(context)
                ).createMediaSource(mediaItem)

                player.setMediaSource(source)
                player.prepare()
                player.playWhenReady = true
                _uiState.update {
                    it.copy(
                        isPlayingFromCache = true,
                        activeQualityLabel = "Imported",
                        availableQualities = emptyList()
                    )
                }
                return@launch
            }

            // 1. Offline-first check: if ANY format of this videoId is 100% cached, play straight from SimpleCache!
            val fullyCachedKey = cacheManager.findFullyCachedKey(track.videoId, prefs.preferredQuality.label)
            if (fullyCachedKey != null) {
                val cachedQual = fullyCachedKey.substringAfter(":", "360p")
                val mediaItem = buildMediaItem(
                    track = track,
                    uri = ITubeCacheManager.offlinePlaceholderUri(fullyCachedKey),
                    cacheKey = fullyCachedKey
                )
                val source = ProgressiveMediaSource.Factory(
                    cacheManager.createOfflineOnlyDataSourceFactory()
                ).createMediaSource(mediaItem)

                player.setMediaSource(source)
                player.prepare()
                player.playWhenReady = true
                _uiState.update {
                    it.copy(
                        isPlayingFromCache = true,
                        activeQualityLabel = cachedQual,
                        availableQualities = emptyList()
                    )
                }
                return@launch
            }

            // 2. Direct HTTP/HTTPS media URL (e.g. DirectMediaProvider or local test fixtures)
            if (track.sourceUrl.endsWith(".mp4", ignoreCase = true) ||
                track.sourceUrl.endsWith(".mp3", ignoreCase = true) ||
                track.sourceUrl.endsWith(".m4a", ignoreCase = true) ||
                track.sourceUrl.endsWith(".webm", ignoreCase = true)
            ) {
                val quality = prefs.preferredQuality.label
                val cacheKey = cacheManager.cacheKeyFor(track.videoId, quality)
                playRemoteUrl(player, track, track.sourceUrl, null, cacheKey, quality)
                return@launch
            }

            // 3. Online resolution via NewPipeMediaProvider
            try {
                val resolved = mediaProvider.resolveStream(
                    videoIdOrUrl = track.sourceUrl.ifBlank { track.videoId },
                    preferredQuality = prefs.preferredQuality
                )
                val enrichedTrack = track.copy(
                    title = resolved.title.ifBlank { track.title },
                    author = resolved.author.ifBlank { track.author },
                    thumbnailUrl = resolved.thumbnailUrl.ifBlank { track.thumbnailUrl },
                    durationSeconds = if (resolved.durationSeconds > 0) resolved.durationSeconds else track.durationSeconds,
                    viewCount = if (resolved.viewCount > 0) resolved.viewCount else track.viewCount
                )
                dao.updateVideoMetadata(
                    videoId = enrichedTrack.videoId,
                    title = enrichedTrack.title,
                    author = enrichedTrack.author,
                    thumbnailUrl = enrichedTrack.thumbnailUrl,
                    durationSeconds = enrichedTrack.durationSeconds,
                    viewCount = enrichedTrack.viewCount
                )

                _uiState.update { state ->
                    val updatedQueue = state.queue.toMutableList()
                    if (index in updatedQueue.indices) {
                        updatedQueue[index] = enrichedTrack
                    }
                    state.copy(
                        queue = updatedQueue,
                        availableQualities = resolved.availableQualities,
                        activeQualityLabel = resolved.qualityLabel,
                        relatedTracks = resolved.relatedTracks
                    )
                }

                val cacheKey = cacheManager.cacheKeyFor(enrichedTrack.videoId, resolved.qualityLabel)
                playRemoteUrl(
                    player = player,
                    track = enrichedTrack,
                    streamUrl = resolved.streamUrl,
                    audioUrl = resolved.audioUrl,
                    cacheKey = cacheKey,
                    qualityLabel = resolved.qualityLabel
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isPlaying = false,
                        errorMessage = if (e.message?.contains("Unable to resolve host", true) == true) {
                            "Offline: this song is not cached yet"
                        } else {
                            e.localizedMessage ?: "Failed to load stream"
                        }
                    )
                }
            }
        }
    }

    private fun playRemoteUrl(
        player: ExoPlayer,
        track: MediaTrack,
        streamUrl: String,
        audioUrl: String?,
        cacheKey: String,
        qualityLabel: String,
        seekPositionMs: Long = 0L
    ) {
        val prefs = settings.state.value
        val canCache = prefs.cacheModeEnabled && cacheManager.hasEnoughDiskSpace(prefs.maxCacheSizeMb)
        if (prefs.cacheModeEnabled && !canCache) {
            _uiState.update {
                it.copy(toastMessage = "Not Enough space for caching video. Please free up space on your device.")
            }
        }

        val playbackFactory = cacheManager.createPlaybackDataSourceFactory()
        val videoItem = buildMediaItem(
            track = track,
            uri = Uri.parse(streamUrl),
            cacheKey = cacheKey
        )
        val videoSource = ProgressiveMediaSource.Factory(playbackFactory).createMediaSource(videoItem)

        val finalSource = if (!audioUrl.isNullOrBlank()) {
            val audioItem = buildMediaItem(
                track = track,
                uri = Uri.parse(audioUrl),
                cacheKey = "${cacheKey}_audio"
            )
            val audioSource = ProgressiveMediaSource.Factory(playbackFactory).createMediaSource(audioItem)
            MergingMediaSource(videoSource, audioSource)
        } else {
            videoSource
        }

        player.setMediaSource(finalSource)
        if (seekPositionMs > 0L) {
            player.seekTo(seekPositionMs)
        }
        player.prepare()
        player.playWhenReady = true
        _uiState.update {
            it.copy(
                isPlayingFromCache = false,
                activeQualityLabel = qualityLabel,
                isHdQuality = qualityLabel.removeSuffix("p").toIntOrNull()?.let { h -> h >= 720 } ?: false
            )
        }

        // Only cache when Cache Mode is ON (when OFF, acts as a pure streaming YouTube player)
        if (canCache && audioUrl.isNullOrBlank()) {
            cacheManager.startBackgroundCaching(
                videoId = track.videoId,
                quality = qualityLabel,
                streamUrl = streamUrl,
                maxCacheSizeMb = prefs.maxCacheSizeMb
            )
        }
    }

    /**
     * Switches video quality live mid-playback without losing current position.
     */
    fun selectStreamQuality(option: StreamOption) {
        val player = _playerFlow.value ?: return
        val track = _uiState.value.currentTrack ?: return
        val resumePos = player.currentPosition.coerceAtLeast(0L)
        VideoQuality.fromLabel(option.label).let { q ->
            if (q.label == option.label) settings.setPreferredQuality(q)
        }
        val cacheKey = cacheManager.cacheKeyFor(track.videoId, option.label)
        playRemoteUrl(
            player = player,
            track = track,
            streamUrl = option.videoUrl,
            audioUrl = option.audioUrl,
            cacheKey = cacheKey,
            qualityLabel = option.label,
            seekPositionMs = resumePos
        )
        _uiState.update { it.copy(toastMessage = "Switched to ${option.label}") }
    }

    private fun buildMediaItem(track: MediaTrack, uri: Uri, cacheKey: String): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.author)
            .setArtworkUri(track.thumbnailUrl.takeIf { it.isNotBlank() }?.let { Uri.parse(it) })
            .build()

        return MediaItem.Builder()
            .setMediaId(track.videoId)
            .setUri(uri)
            .setCustomCacheKey(cacheKey)
            .setMediaMetadata(metadata)
            .build()
    }

    fun togglePlayPause() {
        val p = _playerFlow.value ?: return
        if (p.isPlaying) {
            p.pause()
        } else {
            if (p.playbackState == Player.STATE_ENDED) {
                p.seekTo(0L)
            }
            p.play()
        }
    }

    fun seekTo(positionMs: Long) {
        _playerFlow.value?.seekTo(positionMs.coerceAtLeast(0L))
        _uiState.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun skipNext() {
        val state = _uiState.value
        val q = state.queue
        if (q.isEmpty()) return

        val nextIdx = when {
            state.shuffleEnabled && q.size > 1 -> {
                (q.indices.filter { it != state.currentIndex }).random()
            }
            state.currentIndex + 1 < q.size -> state.currentIndex + 1
            state.repeatMode == RepeatMode.ALL -> 0
            state.autoplayEnabled && state.relatedTracks.isNotEmpty() -> {
                val existingIds = q.map { it.videoId }.toSet()
                val nextRelated = state.relatedTracks.firstOrNull { it.videoId !in existingIds }
                if (nextRelated != null) {
                    val newQueue = q + nextRelated
                    _uiState.update { it.copy(queue = newQueue, currentIndex = newQueue.lastIndex) }
                    loadAndPlayIndex(newQueue.lastIndex)
                }
                return
            }
            else -> return
        }
        selectQueueIndex(nextIdx)
    }

    fun skipPrevious() {
        val state = _uiState.value
        val p = _playerFlow.value
        if (p != null && p.currentPosition > 3000L) {
            p.seekTo(0L)
            return
        }
        val q = state.queue
        if (q.isEmpty()) return
        val prevIdx = when {
            state.currentIndex > 0 -> state.currentIndex - 1
            state.repeatMode == RepeatMode.ALL -> q.lastIndex
            else -> 0
        }
        selectQueueIndex(prevIdx)
    }

    private fun handleTrackEnded() {
        val state = _uiState.value
        if (state.repeatMode == RepeatMode.ONE) {
            _playerFlow.value?.let {
                it.seekTo(0L)
                it.play()
            }
        } else {
            skipNext()
        }
    }

    fun cycleRepeatMode() {
        val next = when (_uiState.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        _uiState.update { it.copy(repeatMode = next) }
    }

    fun toggleShuffle() {
        _uiState.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun toggleAutoplay() {
        val next = !_uiState.value.autoplayEnabled
        settings.setAutoplayEnabled(next)
        _uiState.update { it.copy(autoplayEnabled = next) }
    }

    fun setVolumePercent(percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        _playerFlow.value?.volume = clamped / 100f
        _uiState.update { it.copy(volumePercent = clamped) }
    }

    fun setEqualizerLevels(bass: Float, treble: Float) {
        settings.setEqualizer(bass, treble)
        audioEffectsController.applyLevels(bass, treble)
    }

    fun setSleepTimerMinutes(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _uiState.update {
                it.copy(sleepTimerRemainingSeconds = 0L, toastMessage = "sleep timer off")
            }
            return
        }
        var remaining = minutes * 60L
        _uiState.update {
            it.copy(
                sleepTimerRemainingSeconds = remaining,
                toastMessage = "sleep timer set to $minutes minutes"
            )
        }
        sleepTimerJob = scope.launch {
            while (remaining > 0 && isActive) {
                delay(1000L)
                remaining -= 1
                _uiState.update { it.copy(sleepTimerRemainingSeconds = remaining) }
            }
            if (remaining <= 0) {
                _playerFlow.value?.pause()
                _uiState.update {
                    it.copy(
                        sleepTimerRemainingSeconds = 0L,
                        toastMessage = "sleep timer stopped music"
                    )
                }
            }
        }
    }

    /**
     * Implements iTube 3.8.10's Heart button "Add more songs like <title>?"
     * Appends related tracks to the current queue.
     */
    fun appendRelatedTracksToQueue(): Int {
        val state = _uiState.value
        val existingIds = state.queue.map { it.videoId }.toSet()
        val toAdd = state.relatedTracks.filter { it.videoId !in existingIds }.take(10)
        if (toAdd.isEmpty()) return 0
        _uiState.update {
            it.copy(
                queue = it.queue + toAdd,
                toastMessage = "${toAdd.size} videos added to playlist"
            )
        }
        return toAdd.size
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun stopAndRelease() {
        sleepTimerJob?.cancel()
        resolveJob?.cancel()
        _playerFlow.value?.pause()
        mediaController?.release()
        mediaController = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
    }
}
