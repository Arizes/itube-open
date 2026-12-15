package org.itubeopen.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.itubeopen.app.cache.ActiveCacheProgress
import org.itubeopen.app.data.db.VideoEntity
import org.itubeopen.app.data.media.MediaTrack
import org.itubeopen.app.data.media.toTrack
import org.itubeopen.app.ui.components.EditBatchActionBar
import org.itubeopen.app.ui.components.SubHeaderSummaryRow
import org.itubeopen.app.ui.components.VideoRowLight
import org.itubeopen.app.ui.theme.ITubeColors

/**
 * Recreates history_fragment.xml verbatim:
 * Header: A…Z | History | Edit
 * Sub-header: N Songs | HH:MM:SS Mins. | Shuffle
 * List rows with red "Cached" badges + multi-select Edit batch bar.
 */
@Composable
fun HistoryScreen(
    videos: List<VideoEntity>,
    sortAlpha: Boolean,
    activeCacheProgress: Map<String, ActiveCacheProgress>,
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
        // Header (50dp): A...Z | History | Edit
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .background(ITubeColors.LightBackground),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clickable(onClick = onToggleSort),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "A…Z",
                    color = if (sortAlpha) ITubeColors.AppBlue else ITubeColors.SecondaryText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Light
                )
            }
            Box(
                modifier = Modifier.weight(3f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "History",
                    color = ITubeColors.PrimaryText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Light
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clickable {
                        editMode = !editMode
                        if (!editMode) selectedIds = emptySet()
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (editMode) "Done" else "Edit",
                    color = if (editMode) ITubeColors.AppBlue else ITubeColors.SecondaryText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Light
                )
            }
        }
        HorizontalDivider(color = ITubeColors.LightDivider, thickness = 0.75.dp)

        if (videos.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Press Search to\nPlay Music",
                    color = Color.Black,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Light,
                    textAlign = TextAlign.Center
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
