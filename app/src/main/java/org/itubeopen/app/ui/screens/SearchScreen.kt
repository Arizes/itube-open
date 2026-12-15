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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import org.itubeopen.app.cache.ActiveCacheProgress
import org.itubeopen.app.data.db.SearchHistoryEntity
import org.itubeopen.app.data.media.ChannelResult
import org.itubeopen.app.data.media.MediaTrack
import org.itubeopen.app.data.media.RemotePlaylistResult
import org.itubeopen.app.data.media.SearchFilter
import org.itubeopen.app.ui.SearchUiState
import org.itubeopen.app.ui.components.FivePulseLoader
import org.itubeopen.app.ui.components.VideoRowLight
import org.itubeopen.app.ui.theme.ITubeColors

@Composable
fun SearchScreen(
    state: SearchUiState,
    searchHistory: List<SearchHistoryEntity>,
    activeCacheProgress: Map<String, ActiveCacheProgress>,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String?) -> Unit,
    onClearSearch: () -> Unit,
    onFilterSelected: (SearchFilter) -> Unit,
    onOpenSettings: () -> Unit,
    onPlayTrack: (List<MediaTrack>, Int) -> Unit,
    onTrackInfo: (MediaTrack) -> Unit,
    onOpenRemotePlaylist: (RemotePlaylistResult) -> Unit,
    onOpenRemoteChannel: (ChannelResult) -> Unit,
    onCloseDrillDown: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ITubeColors.LightBackground)
    ) {
        // Drill-down header if viewing a remote playlist or channel
        if (state.drillDownTitle != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .background(ITubeColors.LightBackground)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onCloseDrillDown) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = ITubeColors.PrimaryText
                    )
                }
                Text(
                    text = state.drillDownTitle,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Light,
                    color = ITubeColors.PrimaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            HorizontalDivider(color = ITubeColors.LightDivider)

            if (state.isSearching) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    FivePulseLoader()
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(state.drillDownTracks, key = { idx, t -> "${t.videoId}_$idx" }) { idx, track ->
                        VideoRowLight(
                            track = track,
                            cachingProgress = activeCacheProgress[track.videoId]?.fraction,
                            onClick = { onPlayTrack(state.drillDownTracks, idx) },
                            onInfoClick = { onTrackInfo(track) }
                        )
                    }
                }
            }
            return
        }

        // Top Search Bar (50dp) matching search_fragment.xml
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .background(ITubeColors.LightBackground)
                .padding(start = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "Search",
                tint = ITubeColors.MetaText,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (state.query.isEmpty()) {
                    Text(
                        text = "Search videos…",
                        color = ITubeColors.SecondaryText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Light
                    )
                }
                BasicTextField(
                    value = state.query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = ITubeColors.PrimaryText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Normal
                    ),
                    cursorBrush = SolidColor(ITubeColors.AppBlue),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmitSearch(null) }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (state.query.isNotEmpty()) {
                Text(
                    text = "Clear",
                    color = ITubeColors.AppBlue,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .clickable(onClick = onClearSearch)
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
            IconButton(onClick = onOpenSettings) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "Settings",
                    tint = ITubeColors.MetaText
                )
            }
        }

        // 4-way Segmented Filter Strip (40dp) matching search_fragment.xml
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .border(0.5.dp, ITubeColors.LightDivider)
        ) {
            SearchFilter.entries.forEach { filter ->
                val selected = state.filter == filter
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .background(if (selected) ITubeColors.LightBackground else ITubeColors.LightBottomBar)
                        .clickable { onFilterSelected(filter) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = filter.label,
                        color = if (selected) ITubeColors.AppBlue else ITubeColors.MetaText,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1
                    )
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(ITubeColors.AppBlue)
                        )
                    }
                }
            }
        }

        // Body
        when {
            state.isSearching -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    FivePulseLoader()
                }
            }
            state.error != null -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = state.error,
                        color = ITubeColors.MetaText,
                        fontSize = 15.sp
                    )
                }
            }
            state.suggestions.isNotEmpty() && !state.hasSearched -> {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(state.suggestions) { suggestion ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSubmitSearch(suggestion) }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = ITubeColors.SecondaryText,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = suggestion,
                                color = ITubeColors.PrimaryText,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Light,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        HorizontalDivider(color = ITubeColors.LightDivider, thickness = 0.5.dp)
                    }
                }
            }
            !state.hasSearched -> {
                if (searchHistory.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "No Search History",
                            color = Color.Black,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Light
                        )
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(searchHistory, key = { it.query }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSubmitSearch(item.query) }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = ITubeColors.SecondaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = item.query,
                                    color = ITubeColors.PrimaryText,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Light
                                )
                            }
                            HorizontalDivider(color = ITubeColors.LightDivider, thickness = 0.5.dp)
                        }
                    }
                }
            }
            state.filter == SearchFilter.PLAYLISTS -> {
                if (state.playlistResults.isEmpty()) {
                    EmptySearchResults()
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(state.playlistResults, key = { it.playlistId + it.name }) { pl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenRemotePlaylist(pl) }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = pl.thumbnailUrl,
                                    contentDescription = pl.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .width(110.dp)
                                        .height(66.dp)
                                        .background(Color.Black)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(pl.uploader, fontSize = 12.sp, color = ITubeColors.MetaText)
                                    if (pl.streamCount > 0) {
                                        Text("${pl.streamCount} Videos", fontSize = 12.sp, color = ITubeColors.AppBlue)
                                    }
                                }
                            }
                            HorizontalDivider(color = ITubeColors.LightDivider, thickness = 0.5.dp)
                        }
                    }
                }
            }
            state.filter == SearchFilter.CHANNELS -> {
                if (state.channelResults.isEmpty()) {
                    EmptySearchResults()
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(state.channelResults, key = { it.channelId + it.name }) { ch ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenRemoteChannel(ch) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = ch.thumbnailUrl,
                                    contentDescription = ch.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(CircleShape)
                                        .background(ITubeColors.LightBottomBar)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ch.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (ch.subscriberCount > 0) {
                                        Text("${String.format("%,d", ch.subscriberCount)} subscribers", fontSize = 12.sp, color = ITubeColors.MetaText)
                                    }
                                }
                            }
                            HorizontalDivider(color = ITubeColors.LightDivider, thickness = 0.5.dp)
                        }
                    }
                }
            }
            else -> {
                if (state.videoResults.isEmpty()) {
                    EmptySearchResults()
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        itemsIndexed(state.videoResults, key = { idx, t -> "${t.videoId}_$idx" }) { idx, track ->
                            VideoRowLight(
                                track = track,
                                cachingProgress = activeCacheProgress[track.videoId]?.fraction,
                                onClick = { onPlayTrack(state.videoResults, idx) },
                                onInfoClick = { onTrackInfo(track) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptySearchResults() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = "No results",
            color = ITubeColors.MetaText,
            fontSize = 18.sp,
            fontWeight = FontWeight.Light
        )
    }
}
