package org.itubeopen.app

import android.Manifest
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.AccessTimeFilled
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import org.itubeopen.app.data.media.MediaTrack
import org.itubeopen.app.ui.ITubeTab
import org.itubeopen.app.ui.ITubeViewModel
import org.itubeopen.app.ui.components.AddToPlaylistDialog
import org.itubeopen.app.ui.components.ExitChoiceDialog
import org.itubeopen.app.ui.components.SettingsDialog
import org.itubeopen.app.ui.components.SleepTimerDialog
import org.itubeopen.app.ui.components.TrackInfoDialog
import org.itubeopen.app.ui.screens.HistoryScreen
import org.itubeopen.app.ui.screens.MusicStoriesScreen
import org.itubeopen.app.ui.screens.PlayerScreen
import org.itubeopen.app.ui.screens.PlaylistsScreen
import org.itubeopen.app.ui.screens.SearchScreen
import org.itubeopen.app.ui.theme.ITubeColors
import org.itubeopen.app.ui.theme.ITubeTheme

class MainActivity : ComponentActivity() {

    private val viewModel: ITubeViewModel by viewModels()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* optional on API 33+ */ }

    private val legacyFolderPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            viewModel.importLegacyFolder(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        handleIntent(intent)

        setContent {
            ITubeTheme {
                ITubeRootScreen(
                    viewModel = viewModel,
                    onOrientationLockChanged = { locked ->
                        requestedOrientation = if (locked) {
                            ActivityInfo.SCREEN_ORIENTATION_LOCKED
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        }
                    },
                    onShareTrack = { track -> shareTrack(track) },
                    onImportLegacyVideos = { legacyFolderPickerLauncher.launch(null) },
                    onMoveToBackground = { moveTaskToBack(true) },
                    onExitApp = {
                        viewModel.playback.stopAndRelease()
                        finish()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString?.let { viewModel.handleIncomingUrlOrText(it) }
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let {
                viewModel.handleIncomingUrlOrText(it)
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun shareTrack(track: MediaTrack) {
        val url = track.sourceUrl.ifBlank { "https://www.youtube.com/watch?v=${track.videoId}" }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, track.title)
            putExtra(Intent.EXTRA_TEXT, "${track.title}\n$url")
        }
        startActivity(Intent.createChooser(shareIntent, "Share song"))
    }
}

@Composable
private fun ITubeRootScreen(
    viewModel: ITubeViewModel,
    onOrientationLockChanged: (Boolean) -> Unit,
    onShareTrack: (MediaTrack) -> Unit,
    onImportLegacyVideos: () -> Unit,
    onMoveToBackground: () -> Unit,
    onExitApp: () -> Unit
) {
    val context = LocalContext.current
    val selectedTab by viewModel.selectedTab.collectAsState()
    val settingsState by viewModel.settings.state.collectAsState()
    val playbackState by viewModel.playback.uiState.collectAsState()
    val exoPlayer by viewModel.playback.playerFlow.collectAsState()
    val historyVideos by viewModel.historyVideos.collectAsState()
    val historySortAlpha by viewModel.historySortAlpha.collectAsState()
    val favoriteVideos by viewModel.favoriteVideos.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val openPlaylistId by viewModel.openPlaylistId.collectAsState()
    val openPlaylistVideos by viewModel.openPlaylistVideos.collectAsState()
    val playlistSortAlpha by viewModel.playlistSortAlpha.collectAsState()
    val searchState by viewModel.searchState.collectAsState()
    val searchHistory by viewModel.searchHistory.collectAsState()
    val chartsState by viewModel.chartsState.collectAsState()
    val activeCacheProgress by viewModel.cacheManager.activeProgress.collectAsState()
    val totalCacheBytes by viewModel.cacheManager.totalCacheBytes.collectAsState()
    val appMessage by viewModel.appMessage.collectAsState()

    var showSettingsDialog by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    var pendingPlaylistTracks by remember { mutableStateOf<List<MediaTrack>?>(null) }
    var infoTrack by remember { mutableStateOf<MediaTrack?>(null) }

    LaunchedEffect(appMessage) {
        appMessage?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.clearAppMessage()
        }
    }

    LaunchedEffect(playbackState.toastMessage) {
        playbackState.toastMessage?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.playback.clearToast()
        }
    }

    BackHandler {
        when {
            selectedTab == ITubeTab.SEARCH && searchState.drillDownTitle != null -> viewModel.closeSearchDrillDown()
            selectedTab == ITubeTab.MUSIC_STORIES && chartsState.selectedGenre != null -> viewModel.closeGenreChart()
            selectedTab == ITubeTab.PLAYLISTS && openPlaylistId != null -> viewModel.openPlaylist(null)
            playbackState.isPlaying -> showExitDialog = true
            else -> onExitApp()
        }
    }

    val isDarkTab = selectedTab == ITubeTab.PLAYER
    val favoriteIds = remember(favoriteVideos) { favoriteVideos.map { it.videoId }.toSet() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isDarkTab) ITubeColors.PlayerBlack else ITubeColors.LightBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (selectedTab) {
                ITubeTab.SEARCH -> SearchScreen(
                    state = searchState,
                    searchHistory = searchHistory,
                    activeCacheProgress = activeCacheProgress,
                    onQueryChange = viewModel::updateSearchQuery,
                    onSubmitSearch = viewModel::submitSearch,
                    onClearSearch = viewModel::clearSearch,
                    onFilterSelected = viewModel::setSearchFilter,
                    onOpenSettings = { showSettingsDialog = true },
                    onPlayTrack = viewModel::playAndSwitchToPlayer,
                    onTrackInfo = { infoTrack = it },
                    onOpenRemotePlaylist = viewModel::openRemotePlaylist,
                    onOpenRemoteChannel = viewModel::openRemoteChannel,
                    onCloseDrillDown = viewModel::closeSearchDrillDown
                )

                ITubeTab.MUSIC_STORIES -> MusicStoriesScreen(
                    chartsState = chartsState,
                    onSelectGenre = viewModel::openGenreChart,
                    onCloseChart = viewModel::closeGenreChart,
                    onPlayChartEntry = viewModel::playChartEntry
                )

                ITubeTab.HISTORY -> HistoryScreen(
                    videos = historyVideos,
                    sortAlpha = historySortAlpha,
                    activeCacheProgress = activeCacheProgress,
                    onToggleSort = viewModel::toggleHistorySort,
                    onPlayAt = { idx -> viewModel.playVideoEntities(historyVideos, idx) },
                    onShuffleAll = { viewModel.playVideoEntities(historyVideos, 0, shuffle = true) },
                    onTrackInfo = { infoTrack = it },
                    onAddSelectedToPlaylist = { tracks -> pendingPlaylistTracks = tracks },
                    onDeleteSelected = viewModel::removeFromHistory
                )

                ITubeTab.PLAYLISTS -> PlaylistsScreen(
                    playlists = playlists,
                    favoritesCount = favoriteVideos.size,
                    currentQueueSize = playbackState.queue.size,
                    openPlaylistId = openPlaylistId,
                    openPlaylistVideos = openPlaylistVideos,
                    sortAlpha = playlistSortAlpha,
                    activeCacheProgress = activeCacheProgress,
                    onOpenPlaylist = viewModel::openPlaylist,
                    onCreatePlaylist = { name -> viewModel.createPlaylist(name) },
                    onSaveCurrentQueueAsPlaylist = { name ->
                        viewModel.createPlaylist(name, playbackState.queue)
                    },
                    onRenamePlaylist = viewModel::renamePlaylist,
                    onDeletePlaylist = viewModel::deletePlaylist,
                    onToggleSort = viewModel::togglePlaylistSort,
                    onPlayAt = { idx -> viewModel.playVideoEntities(openPlaylistVideos, idx) },
                    onShuffleAll = { viewModel.playVideoEntities(openPlaylistVideos, 0, shuffle = true) },
                    onTrackInfo = { infoTrack = it },
                    onAddSelectedToPlaylist = { tracks -> pendingPlaylistTracks = tracks },
                    onRemoveSelectedFromPlaylist = viewModel::removeTracksFromPlaylist
                )

                ITubeTab.PLAYER -> PlayerScreen(
                    state = playbackState,
                    player = exoPlayer,
                    activeCacheProgress = playbackState.currentTrack?.videoId?.let { activeCacheProgress[it] },
                    cacheModeEnabled = settingsState.cacheModeEnabled,
                    isCurrentFavorite = playbackState.currentTrack?.videoId in favoriteIds,
                    bassLevel = settingsState.bassLevel,
                    trebleLevel = settingsState.trebleLevel,
                    onToggleCacheMode = viewModel::toggleCacheMode,
                    onSelectQuality = viewModel.playback::selectStreamQuality,
                    onTogglePlayPause = viewModel.playback::togglePlayPause,
                    onSeekTo = viewModel.playback::seekTo,
                    onPrev = viewModel.playback::skipPrevious,
                    onNext = viewModel.playback::skipNext,
                    onCycleRepeat = viewModel.playback::cycleRepeatMode,
                    onToggleShuffle = viewModel.playback::toggleShuffle,
                    onToggleAutoplay = viewModel.playback::toggleAutoplay,
                    onAddToPlaylist = { track -> pendingPlaylistTracks = listOf(track) },
                    onOpenSleepTimer = { showSleepTimerDialog = true },
                    onShare = onShareTrack,
                    onVolumeChange = viewModel.playback::setVolumePercent,
                    onEqualizerChange = viewModel.playback::setEqualizerLevels,
                    onToggleFavorite = viewModel::toggleFavorite,
                    onAddMoreLikeCurrent = { viewModel.playback.appendRelatedTracksToQueue() },
                    onSelectQueueIndex = viewModel.playback::selectQueueIndex
                )
            }
        }

        // Exact 5-icon bottom bar (switches between light #F5F5F5 and dark #000000 on Player tab)
        ITubeBottomBar(
            selectedTab = selectedTab,
            isDark = isDarkTab,
            onSelectTab = viewModel::selectTab
        )
    }

    // Dialogs
    pendingPlaylistTracks?.let { tracks ->
        AddToPlaylistDialog(
            playlists = playlists,
            onDismiss = { pendingPlaylistTracks = null },
            onSelectPlaylist = { plId -> viewModel.addTracksToPlaylist(plId, tracks) },
            onCreateNewPlaylist = { name -> viewModel.createPlaylist(name, tracks) }
        )
    }

    infoTrack?.let { track ->
        TrackInfoDialog(
            track = track,
            onDismiss = { infoTrack = null },
            onAddToPlaylist = { pendingPlaylistTracks = listOf(track) },
            onToggleFavorite = { viewModel.toggleFavorite(track) },
            onShare = { onShareTrack(track) },
            onRemoveCache = { viewModel.cacheManager.removeCachedVideo(track.videoId) }
        )
    }

    if (showSleepTimerDialog) {
        SleepTimerDialog(
            activeRemainingSeconds = playbackState.sleepTimerRemainingSeconds,
            onDismiss = { showSleepTimerDialog = false },
            onSetMinutes = viewModel.playback::setSleepTimerMinutes
        )
    }

    if (showSettingsDialog) {
        SettingsDialog(
            settings = settingsState,
            totalCacheBytes = totalCacheBytes,
            onDismiss = { showSettingsDialog = false },
            onToggleCacheMode = viewModel::setCacheMode,
            onSelectQuality = viewModel::setVideoQuality,
            onToggleOrientationLock = { locked ->
                viewModel.settings.setOrientationLocked(locked)
                onOrientationLockChanged(locked)
            },
            onDeleteCachedFiles = viewModel::deleteAllCachedFiles,
            onClearHistory = viewModel::clearAllHistory,
            onClearSearchHistory = viewModel::clearSearchHistory,
            onClearFavorites = viewModel::clearFavorites,
            onOpenSleepTimer = { showSleepTimerDialog = true },
            onImportLegacyVideos = onImportLegacyVideos
        )
    }

    if (showExitDialog) {
        ExitChoiceDialog(
            onDismiss = { showExitDialog = false },
            onBackground = {
                showExitDialog = false
                onMoveToBackground()
            },
            onExit = {
                showExitDialog = false
                onExitApp()
            }
        )
    }
}

@Composable
private fun ITubeBottomBar(
    selectedTab: ITubeTab,
    isDark: Boolean,
    onSelectTab: (ITubeTab) -> Unit
) {
    val bgColor = if (isDark) ITubeColors.PlayerBlack else ITubeColors.LightBottomBar
    val inactiveColor = if (isDark) Color(0xFFB0B0B0) else ITubeColors.InactiveTabIcon
    val dividerColor = if (isDark) Color(0xFF222222) else ITubeColors.LightDivider

    Column(modifier = Modifier.fillMaxWidth().background(bgColor)) {
        HorizontalDivider(color = dividerColor, thickness = 0.75.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val items = listOf(
                Triple(ITubeTab.SEARCH, Icons.Rounded.Search, Icons.Outlined.Search),
                Triple(ITubeTab.MUSIC_STORIES, Icons.Rounded.LocalFireDepartment, Icons.Outlined.LocalFireDepartment),
                Triple(ITubeTab.HISTORY, Icons.Rounded.AccessTimeFilled, Icons.Outlined.AccessTime),
                Triple(ITubeTab.PLAYLISTS, Icons.Rounded.QueueMusic, Icons.AutoMirrored.Outlined.QueueMusic),
                Triple(ITubeTab.PLAYER, Icons.Rounded.MusicNote, Icons.Outlined.MusicNote)
            )

            items.forEach { (tab, activeIcon, inactiveIcon) ->
                val isSelected = selectedTab == tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clickable { onSelectTab(tab) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isSelected) activeIcon else inactiveIcon,
                        contentDescription = tab.name,
                        tint = if (isSelected) ITubeColors.AppBlue else inactiveColor,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}
