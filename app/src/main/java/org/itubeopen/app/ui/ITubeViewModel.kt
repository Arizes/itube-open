package org.itubeopen.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.itubeopen.app.ITubeOpenApp
import org.itubeopen.app.data.db.PlaylistEntity
import org.itubeopen.app.data.db.VideoEntity
import org.itubeopen.app.data.media.ChannelResult
import org.itubeopen.app.data.media.ChartEntry
import org.itubeopen.app.data.media.MediaTrack
import org.itubeopen.app.data.media.MusicGenre
import org.itubeopen.app.data.media.NewPipeMediaProvider
import org.itubeopen.app.data.media.RemotePlaylistResult
import org.itubeopen.app.data.media.SearchFilter
import org.itubeopen.app.data.media.toTrack
import org.itubeopen.app.data.prefs.VideoQuality

enum class ITubeTab {
    SEARCH, MUSIC_STORIES, HISTORY, PLAYLISTS, PLAYER
}

data class SearchUiState(
    val query: String = "",
    val filter: SearchFilter = SearchFilter.RELEVANCE,
    val isSearching: Boolean = false,
    val suggestions: List<String> = emptyList(),
    val videoResults: List<MediaTrack> = emptyList(),
    val playlistResults: List<RemotePlaylistResult> = emptyList(),
    val channelResults: List<ChannelResult> = emptyList(),
    val drillDownTitle: String? = null,
    val drillDownTracks: List<MediaTrack> = emptyList(),
    val error: String? = null,
    val hasSearched: Boolean = false
)

data class ChartsUiState(
    val selectedGenre: MusicGenre? = null,
    val entries: List<ChartEntry> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
)

class ITubeViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ITubeOpenApp
    private val dao = app.database.dao()
    val settings = app.settings
    val cacheManager = app.cacheManager
    val playback = app.playbackCoordinator
    val audioEffects = app.audioEffectsController

    private val _selectedTab = MutableStateFlow(ITubeTab.HISTORY)
    val selectedTab: StateFlow<ITubeTab> = _selectedTab.asStateFlow()

    private val _historySortAlpha = MutableStateFlow(false)
    val historySortAlpha: StateFlow<Boolean> = _historySortAlpha.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val historyVideos: StateFlow<List<VideoEntity>> = _historySortAlpha
        .flatMapLatest { alpha ->
            if (alpha) dao.observeHistoryAlphabetical() else dao.observeHistoryRecent()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoriteVideos: StateFlow<List<VideoEntity>> = dao.observeFavorites()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlists = dao.observePlaylistsWithCounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val searchHistory = dao.observeSearchHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _openPlaylistId = MutableStateFlow<Long?>(null)
    val openPlaylistId: StateFlow<Long?> = _openPlaylistId.asStateFlow()

    private val _playlistSortAlpha = MutableStateFlow(false)
    val playlistSortAlpha: StateFlow<Boolean> = _playlistSortAlpha.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val openPlaylistVideos: StateFlow<List<VideoEntity>> = _openPlaylistId
        .flatMapLatest { id ->
            if (id == null) {
                kotlinx.coroutines.flow.flowOf(emptyList())
            } else if (id == FAVORITES_PLAYLIST_ID) {
                dao.observeFavorites()
            } else {
                _playlistSortAlpha.flatMapLatest { alpha ->
                    if (alpha) dao.observePlaylistVideosAlphabetical(id)
                    else dao.observePlaylistVideos(id)
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _chartsState = MutableStateFlow(ChartsUiState())
    val chartsState: StateFlow<ChartsUiState> = _chartsState.asStateFlow()

    private val _appMessage = MutableStateFlow<String?>(null)
    val appMessage: StateFlow<String?> = _appMessage.asStateFlow()

    private var suggestionJob: Job? = null
    private var searchJob: Job? = null

    init {
        // Silently auto-populate legacy iTube/PlayTube cached videos AND enrich existing imports
        // with their real original YouTube song titles, artists, and thumbnails!
        viewModelScope.launch {
            val result = app.legacyImporter.autoScanLegacyDirectories()
            val enriched = app.legacyImporter.enrichExistingImportedVideos()
            when {
                result.importedCount > 0 -> {
                    _appMessage.value = "Imported ${result.importedCount} legacy iTube cached videos"
                }
                enriched > 0 -> {
                    _appMessage.value = "Restored titles & previews for $enriched imported videos"
                }
            }
        }
    }

    fun importLegacyFolder(treeUri: Uri) {
        viewModelScope.launch {
            _appMessage.value = "Scanning legacy iTube folder..."
            val result = app.legacyImporter.importFromDocumentTree(treeUri)
            _appMessage.value = when {
                result.importedCount > 0 -> "Imported ${result.importedCount} legacy iTube videos into History"
                result.skippedCount > 0 -> "All ${result.skippedCount} videos were already imported"
                else -> "No legacy iTube cached videos found in selected folder"
            }
        }
    }

    fun selectTab(tab: ITubeTab) {
        _selectedTab.value = tab
    }

    fun toggleHistorySort() {
        _historySortAlpha.value = !_historySortAlpha.value
    }

    fun togglePlaylistSort() {
        _playlistSortAlpha.value = !_playlistSortAlpha.value
    }

    fun openPlaylist(playlistId: Long?) {
        _openPlaylistId.value = playlistId
    }

    // --- Search ---
    fun updateSearchQuery(query: String) {
        _searchState.update { it.copy(query = query, error = null) }
        if (query.isBlank()) {
            _searchState.update {
                it.copy(
                    suggestions = emptyList(),
                    hasSearched = false,
                    drillDownTitle = null,
                    drillDownTracks = emptyList()
                )
            }
            return
        }
        suggestionJob?.cancel()
        suggestionJob = viewModelScope.launch {
            delay(250L)
            val list = app.mediaProvider.getSuggestions(query)
            _searchState.update { it.copy(suggestions = list) }
        }
    }

    fun setSearchFilter(filter: SearchFilter) {
        _searchState.update {
            it.copy(filter = filter, drillDownTitle = null, drillDownTracks = emptyList())
        }
        if (_searchState.value.query.isNotBlank()) {
            submitSearch(_searchState.value.query)
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        suggestionJob?.cancel()
        _searchState.value = SearchUiState(filter = _searchState.value.filter)
    }

    fun submitSearch(queryOverride: String? = null) {
        val q = (queryOverride ?: _searchState.value.query).trim()
        if (q.isBlank()) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            dao.insertSearchQuery(org.itubeopen.app.data.db.SearchHistoryEntity(q))
            _searchState.update {
                it.copy(
                    query = q,
                    isSearching = true,
                    suggestions = emptyList(),
                    hasSearched = true,
                    drillDownTitle = null,
                    drillDownTracks = emptyList(),
                    error = null
                )
            }
            try {
                when (_searchState.value.filter) {
                    SearchFilter.RELEVANCE -> {
                        val videos = app.mediaProvider.searchVideos(q, sortByViews = false)
                        _searchState.update { it.copy(videoResults = videos, isSearching = false) }
                    }
                    SearchFilter.VIEW_COUNT -> {
                        val videos = app.mediaProvider.searchVideos(q, sortByViews = true)
                        _searchState.update { it.copy(videoResults = videos, isSearching = false) }
                    }
                    SearchFilter.PLAYLISTS -> {
                        val pls = app.mediaProvider.searchPlaylists(q)
                        _searchState.update { it.copy(playlistResults = pls, isSearching = false) }
                    }
                    SearchFilter.CHANNELS -> {
                        val chs = app.mediaProvider.searchChannels(q)
                        _searchState.update { it.copy(channelResults = chs, isSearching = false) }
                    }
                }
            } catch (e: Exception) {
                _searchState.update {
                    it.copy(
                        isSearching = false,
                        error = e.localizedMessage ?: "Search failed"
                    )
                }
            }
        }
    }

    fun openRemotePlaylist(item: RemotePlaylistResult) {
        viewModelScope.launch {
            _searchState.update { it.copy(isSearching = true, drillDownTitle = item.name, error = null) }
            try {
                val tracks = app.mediaProvider.getPlaylistTracks(item.url)
                _searchState.update { it.copy(isSearching = false, drillDownTracks = tracks) }
            } catch (e: Exception) {
                _searchState.update {
                    it.copy(isSearching = false, error = "Error while getting playlist songs")
                }
            }
        }
    }

    fun openRemoteChannel(item: ChannelResult) {
        viewModelScope.launch {
            _searchState.update { it.copy(isSearching = true, drillDownTitle = item.name, error = null) }
            try {
                val tracks = app.mediaProvider.getChannelTracks(item.url)
                _searchState.update { it.copy(isSearching = false, drillDownTracks = tracks) }
            } catch (e: Exception) {
                _searchState.update {
                    it.copy(isSearching = false, error = e.localizedMessage ?: "Failed to load channel")
                }
            }
        }
    }

    fun closeSearchDrillDown() {
        _searchState.update { it.copy(drillDownTitle = null, drillDownTracks = emptyList()) }
    }

    // --- Music Stories / Charts ---
    fun openGenreChart(genre: MusicGenre) {
        viewModelScope.launch {
            _chartsState.value = ChartsUiState(selectedGenre = genre, isLoading = true)
            val entries = app.chartsProvider.fetchTopSongs(genre)
            _chartsState.value = ChartsUiState(
                selectedGenre = genre,
                entries = entries,
                isLoading = false,
                error = if (entries.isEmpty()) {
                    "Top 100 Playlist and Genres Playlists requires Internet. If you already watched video from some playlist, you can find it under History tab."
                } else null
            )
        }
    }

    fun closeGenreChart() {
        _chartsState.value = ChartsUiState()
    }

    fun playChartEntry(entry: ChartEntry) {
        viewModelScope.launch {
            _appMessage.value = "Loading ${entry.title}..."
            try {
                val results = app.mediaProvider.searchVideos("${entry.artist} ${entry.title}")
                val first = results.firstOrNull()
                if (first != null) {
                    playAndSwitchToPlayer(listOf(first) + results.drop(1).take(10), 0)
                } else {
                    _appMessage.value = "No results found for ${entry.title}"
                }
            } catch (e: Exception) {
                _appMessage.value = "Unable to load chart track: ${e.localizedMessage ?: "offline"}"
            }
        }
    }

    // --- Playback Actions ---
    fun playAndSwitchToPlayer(tracks: List<MediaTrack>, startIndex: Int) {
        playback.playTracks(tracks, startIndex)
        _selectedTab.value = ITubeTab.PLAYER
    }

    fun playVideoEntities(entities: List<VideoEntity>, startIndex: Int, shuffle: Boolean = false) {
        if (entities.isEmpty()) return
        val tracks = entities.map { it.toTrack() }
        val finalTracks = if (shuffle) tracks.shuffled() else tracks
        val idx = if (shuffle) 0 else startIndex.coerceIn(0, finalTracks.lastIndex)
        playAndSwitchToPlayer(finalTracks, idx)
    }

    fun handleIncomingUrlOrText(text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return
        val videoId = NewPipeMediaProvider.extractVideoId(trimmed)
        val friendlyTitle = if (trimmed.substringBefore("?").substringAfterLast("/").contains(".")) {
            trimmed.substringBefore("?").substringAfterLast("/").substringBeforeLast(".")
        } else {
            "Loading video..."
        }
        val track = MediaTrack(
            videoId = videoId,
            title = friendlyTitle,
            author = if (trimmed.contains("youtu")) "" else "Direct Stream",
            sourceUrl = trimmed
        )
        playAndSwitchToPlayer(listOf(track), 0)
    }

    // --- Library & Playlist CRUD ---
    fun createPlaylist(title: String, initialTracks: List<MediaTrack> = emptyList()) {
        val clean = title.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            val id = dao.insertPlaylist(PlaylistEntity(title = clean))
            initialTracks.forEach { track ->
                dao.ensureAndAddVideoToPlaylist(id, track.toEntity())
            }
            _appMessage.value = if (initialTracks.isEmpty()) {
                "Playlist '$clean' created"
            } else {
                "Saved ${initialTracks.size} songs to '$clean'"
            }
        }
    }

    fun renamePlaylist(playlistId: Long, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            dao.renamePlaylist(playlistId, clean)
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            dao.deletePlaylist(playlistId)
            if (_openPlaylistId.value == playlistId) {
                _openPlaylistId.value = null
            }
        }
    }

    fun addTracksToPlaylist(playlistId: Long, tracks: List<MediaTrack>) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            tracks.forEach { track ->
                dao.ensureAndAddVideoToPlaylist(playlistId, track.toEntity())
            }
            _appMessage.value = if (tracks.size == 1) "Item added to playlist" else "Items added to playlist"
        }
    }

    fun removeTracksFromPlaylist(playlistId: Long, videoIds: List<String>) {
        if (videoIds.isEmpty()) return
        viewModelScope.launch {
            if (playlistId == FAVORITES_PLAYLIST_ID) {
                videoIds.forEach { dao.setFavorite(it, false) }
            } else {
                dao.removeVideosFromPlaylist(playlistId, videoIds)
            }
        }
    }

    fun removeFromHistory(videoIds: List<String>) {
        if (videoIds.isEmpty()) return
        viewModelScope.launch {
            dao.removeFromHistory(videoIds)
        }
    }

    fun toggleFavorite(track: MediaTrack) {
        viewModelScope.launch {
            val existing = dao.getVideo(track.videoId)
            if (existing == null) {
                dao.insertVideoIfAbsent(track.toEntity().copy(isFavorite = true, favoriteOrder = System.currentTimeMillis()))
            } else {
                dao.setFavorite(track.videoId, !existing.isFavorite)
            }
        }
    }

    // --- Settings & Cache Actions ---
    fun setCacheMode(enabled: Boolean) {
        settings.setCacheModeEnabled(enabled)
        _appMessage.value = if (enabled) "Cache Mode ON (saves for offline)" else "Stream Only Mode (no caching)"
    }

    fun toggleCacheMode() {
        setCacheMode(!settings.state.value.cacheModeEnabled)
    }

    fun setVideoQuality(quality: VideoQuality) {
        settings.setPreferredQuality(quality)
        _appMessage.value = "Default quality set to ${quality.label}"
    }

    fun deleteAllCachedFiles() {
        viewModelScope.launch {
            cacheManager.clearAllCachedFiles()
            _appMessage.value = "Cached files deleted"
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            dao.clearAllHistory()
            _appMessage.value = "History cleared"
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            dao.clearSearchHistory()
            _appMessage.value = "Search history cleared"
        }
    }

    fun clearFavorites() {
        viewModelScope.launch {
            dao.clearAllFavorites()
            _appMessage.value = "Favorites cleared"
        }
    }

    fun clearAppMessage() {
        _appMessage.value = null
    }

    companion object {
        const val FAVORITES_PLAYLIST_ID = -100L
    }
}
