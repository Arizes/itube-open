package org.itubeopen.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import org.itubeopen.app.cache.ActiveCacheProgress
import org.itubeopen.app.data.db.PlaylistWithCount
import org.itubeopen.app.data.db.VideoEntity
import org.itubeopen.app.data.media.MediaTrack
import org.itubeopen.app.data.media.toTrack
import org.itubeopen.app.ui.ITubeViewModel
import org.itubeopen.app.ui.components.EditBatchActionBar
import org.itubeopen.app.ui.components.NewPlaylistDialog
import org.itubeopen.app.ui.components.SubHeaderSummaryRow
import org.itubeopen.app.ui.components.VideoRowLight
import org.itubeopen.app.ui.theme.ITubeColors

@Composable
fun PlaylistsScreen(
    playlists: List<PlaylistWithCount>,
    favoritesCount: Int,
    currentQueueSize: Int,
    openPlaylistId: Long?,
    openPlaylistVideos: List<VideoEntity>,
    sortAlpha: Boolean,
    activeCacheProgress: Map<String, ActiveCacheProgress>,
    onOpenPlaylist: (Long?) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onSaveCurrentQueueAsPlaylist: (String) -> Unit,
    onRenamePlaylist: (Long, String) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    onToggleSort: () -> Unit,
    onPlayAt: (Int) -> Unit,
    onShuffleAll: () -> Unit,
    onTrackInfo: (MediaTrack) -> Unit,
    onAddSelectedToPlaylist: (List<MediaTrack>) -> Unit,
    onRemoveSelectedFromPlaylist: (Long, List<String>) -> Unit
) {
    var showNewDialog by remember { mutableStateOf(false) }
    var showSaveQueueDialog by remember { mutableStateOf(false) }
    var renamingPlaylist by remember { mutableStateOf<PlaylistWithCount?>(null) }

    if (showNewDialog) {
        NewPlaylistDialog(
            title = "New Playlist",
            onDismiss = { showNewDialog = false },
            onConfirm = onCreatePlaylist
        )
    }

    if (showSaveQueueDialog) {
        NewPlaylistDialog(
            title = "Save current playlist",
            onDismiss = { showSaveQueueDialog = false },
            onConfirm = onSaveCurrentQueueAsPlaylist
        )
    }

    renamingPlaylist?.let { target ->
        NewPlaylistDialog(
            title = "Rename Playlist",
            initialValue = target.title,
            onDismiss = { renamingPlaylist = null },
            onConfirm = { newTitle -> onRenamePlaylist(target.id, newTitle) }
        )
    }

    // Inner Playlist View
    if (openPlaylistId != null) {
        val playlistTitle = if (openPlaylistId == ITubeViewModel.FAVORITES_PLAYLIST_ID) {
            "Favorite"
        } else {
            playlists.firstOrNull { it.id == openPlaylistId }?.title ?: "Playlist"
        }

        InnerPlaylistView(
            title = playlistTitle,
            videos = openPlaylistVideos,
            sortAlpha = sortAlpha,
            activeCacheProgress = activeCacheProgress,
            onBack = { onOpenPlaylist(null) },
            onToggleSort = onToggleSort,
            onPlayAt = onPlayAt,
            onShuffleAll = onShuffleAll,
            onTrackInfo = onTrackInfo,
            onAddSelectedToPlaylist = onAddSelectedToPlaylist,
            onDeleteSelected = { ids -> onRemoveSelectedFromPlaylist(openPlaylistId, ids) }
        )
        return
    }

    // Main Playlists List
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ITubeColors.LightBackground)
    ) {
        // Header (50dp): Playlists | New
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .background(ITubeColors.LightBackground)
        ) {
            Text(
                text = "Playlists",
                color = ITubeColors.PrimaryText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Light,
                modifier = Modifier.align(Alignment.Center)
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(70.dp)
                    .height(50.dp)
                    .clickable { showNewDialog = true },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "New",
                    color = ITubeColors.SecondaryText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Light
                )
            }
        }
        HorizontalDivider(color = ITubeColors.LightDivider, thickness = 0.75.dp)

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            // Section header: iTube
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ITubeColors.LightBottomBar)
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "iTube",
                        color = ITubeColors.MetaText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            if (currentQueueSize > 0) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showSaveQueueDialog = true }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(ITubeColors.AppBlue.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Save,
                                contentDescription = null,
                                tint = ITubeColors.AppBlue
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Save current playlist",
                                color = ITubeColors.AppBlue,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Normal
                            )
                            Text(
                                text = "$currentQueueSize Songs in queue",
                                color = ITubeColors.SecondaryText,
                                fontSize = 12.sp
                            )
                        }
                    }
                    HorizontalDivider(color = ITubeColors.LightDivider, thickness = 0.5.dp)
                }
            }

            // Built-in Favorites playlist row
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenPlaylist(ITubeViewModel.FAVORITES_PLAYLIST_ID) }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFFEBEE)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = "Favorites",
                            tint = ITubeColors.CachedRed
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Favorite",
                            color = ITubeColors.PrimaryText,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Light
                        )
                        Text(
                            text = "$favoritesCount Songs",
                            color = ITubeColors.SecondaryText,
                            fontSize = 12.sp
                        )
                    }
                }
                HorizontalDivider(color = ITubeColors.LightDivider, thickness = 0.5.dp)
            }

            if (playlists.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No Playlists",
                            color = ITubeColors.SecondaryText,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Light
                        )
                    }
                }
            } else {
                items(playlists, key = { it.id }) { pl ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenPlaylist(pl.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!pl.coverThumbnail.isNullOrBlank()) {
                            AsyncImage(
                                model = pl.coverThumbnail,
                                contentDescription = pl.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, ITubeColors.LightDivider, CircleShape)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(ITubeColors.LightBottomBar),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.QueueMusic,
                                    contentDescription = null,
                                    tint = ITubeColors.MetaText
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pl.title,
                                color = ITubeColors.PrimaryText,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Light,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${pl.videoCount} Songs",
                                color = ITubeColors.SecondaryText,
                                fontSize = 12.sp
                            )
                        }
                        IconButton(onClick = { renamingPlaylist = pl }) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Rename",
                                tint = ITubeColors.SecondaryText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = { onDeletePlaylist(pl.id) }) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = "Delete",
                                tint = ITubeColors.SecondaryText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    HorizontalDivider(color = ITubeColors.LightDivider, thickness = 0.5.dp)
                }
            }
        }
    }
}

@Composable
private fun InnerPlaylistView(
    title: String,
    videos: List<VideoEntity>,
    sortAlpha: Boolean,
    activeCacheProgress: Map<String, ActiveCacheProgress>,
    onBack: () -> Unit,
    onToggleSort: () -> Unit,
    onPlayAt: (Int) -> Unit,
    onShuffleAll: () -> Unit,
    onTrackInfo: (MediaTrack) -> Unit,
    onAddSelectedToPlaylist: (List<MediaTrack>) -> Unit,
    onDeleteSelected: (List<String>) -> Unit
) {
    var editMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    val totalDuration = remember(videos) { videos.sumOf { it.durationSeconds } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ITubeColors.LightBackground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .background(ITubeColors.LightBackground),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = ITubeColors.PrimaryText
                )
            }
            Text(
                text = "A…Z",
                color = if (sortAlpha) ITubeColors.AppBlue else ITubeColors.SecondaryText,
                fontSize = 13.sp,
                modifier = Modifier
                    .clickable(onClick = onToggleSort)
                    .padding(horizontal = 8.dp, vertical = 10.dp)
            )
            Text(
                text = title,
                color = ITubeColors.PrimaryText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Light,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
            )
            Text(
                text = if (editMode) "Done" else "Edit",
                color = if (editMode) ITubeColors.AppBlue else ITubeColors.SecondaryText,
                fontSize = 14.sp,
                modifier = Modifier
                    .clickable {
                        editMode = !editMode
                        if (!editMode) selectedIds = emptySet()
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
        HorizontalDivider(color = ITubeColors.LightDivider, thickness = 0.75.dp)

        if (videos.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Empty playlist",
                    color = ITubeColors.SecondaryText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Light
                )
            }
        } else {
            SubHeaderSummaryRow(
                songCount = videos.size,
                totalDurationSeconds = totalDuration,
                onShuffleClick = onShuffleAll
            )

            LazyColumn(modifier = Modifier.weight(1f)) {
                itemsIndexed(videos, key = { _, v -> v.videoId }) { index, entity ->
                    val track = entity.toTrack()
                    val isSelected = entity.videoId in selectedIds
                    VideoRowLight(
                        track = track,
                        editMode = editMode,
                        isSelected = isSelected,
                        cachingProgress = activeCacheProgress[entity.videoId]?.fraction,
                        onToggleSelect = {
                            selectedIds = if (isSelected) selectedIds - entity.videoId else selectedIds + entity.videoId
                        },
                        onClick = { onPlayAt(index) },
                        onInfoClick = { onTrackInfo(track) }
                    )
                }
            }

            if (editMode) {
                val allSelected = selectedIds.size == videos.size && videos.isNotEmpty()
                EditBatchActionBar(
                    allSelected = allSelected,
                    selectedCount = selectedIds.size,
                    onToggleSelectAll = {
                        selectedIds = if (allSelected) emptySet() else videos.map { it.videoId }.toSet()
                    },
                    onAddToPlaylist = {
                        val tracks = videos.filter { it.videoId in selectedIds }.map { it.toTrack() }
                        onAddSelectedToPlaylist(tracks)
                        editMode = false
                        selectedIds = emptySet()
                    },
                    onDelete = {
                        onDeleteSelected(selectedIds.toList())
                        editMode = false
                        selectedIds = emptySet()
                    }
                )
            }
        }
    }
}
