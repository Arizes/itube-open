package org.itubeopen.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import org.itubeopen.app.data.media.MediaTrack
import org.itubeopen.app.data.media.formatDuration
import org.itubeopen.app.data.media.formatViews
import org.itubeopen.app.ui.theme.ITubeColors

/**
 * Recreates iTube 3.8.10's signature 5-bar FivePulse animated equalizer loader.
 */
@Composable
fun FivePulseLoader(
    modifier: Modifier = Modifier,
    color: Color = ITubeColors.AppBlue,
    barWidth: Dp = 6.dp,
    maxHeight: Dp = 36.dp,
    spacing: Dp = 3.dp
) {
    val transition = rememberInfiniteTransition(label = "five_pulse")
    val bars = (0 until 5).map { idx ->
        transition.animateFloat(
            initialValue = 0.25f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = 520,
                    delayMillis = idx * 90,
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bar_$idx"
        )
    }

    Row(
        modifier = modifier.height(maxHeight),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        bars.forEach { fracState ->
            val frac by fracState
            Box(
                modifier = Modifier
                    .width(barWidth)
                    .height(maxHeight * frac)
                    .background(color, RoundedCornerShape(1.dp))
            )
        }
    }
}

/**
 * Recreates row_video_light.xml from iTube 3.8.10 (114x85dp thumbnail, bold 2-line title,
 * Views count, bold duration + publisher, (i) info button, and red "Cached" badge).
 */
@Composable
fun VideoRowLight(
    track: MediaTrack,
    editMode: Boolean = false,
    isSelected: Boolean = false,
    cachingProgress: Float? = null,
    onToggleSelect: () -> Unit = {},
    onClick: () -> Unit,
    onInfoClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ITubeColors.LightBackground)
            .clickable { if (editMode) onToggleSelect() else onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (editMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() },
                    colors = CheckboxDefaults.colors(checkedColor = ITubeColors.AppBlue)
                )
            }

            Box(
                modifier = Modifier
                    .width(114.dp)
                    .fillMaxHeight()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = track.thumbnailUrl,
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(66.dp)
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(start = 8.dp, top = 4.dp, bottom = 4.dp, end = 6.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = track.title,
                        color = Color.Black,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 19.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!editMode) {
                        IconButton(
                            onClick = onInfoClick,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = "Info",
                                tint = ITubeColors.MetaText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                if (track.viewCount > 0L) {
                    Text(
                        text = "Views: ${formatViews(track.viewCount)}",
                        color = ITubeColors.MetaText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Light,
                        maxLines = 1
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatDuration(track.durationSeconds),
                        color = ITubeColors.MetaText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = track.author,
                        color = ITubeColors.MetaText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Light,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    when {
                        track.isCached -> {
                            Text(
                                text = "Cached",
                                color = ITubeColors.CachedRed,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Normal
                            )
                        }
                        cachingProgress != null -> {
                            Text(
                                text = "${(cachingProgress * 100).toInt()}%",
                                color = ITubeColors.AppBlue,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = ITubeColors.LightDivider, thickness = 0.5.dp)
    }
}

/**
 * Recreates row_shuffle.xml: "<N> Songs | HH:MM:SS Mins. | Shuffle [icon]"
 */
@Composable
fun SubHeaderSummaryRow(
    songCount: Int,
    totalDurationSeconds: Long,
    onShuffleClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().background(ITubeColors.LightBackground)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$songCount Songs",
                color = ITubeColors.PrimaryText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Light
            )
            Spacer(modifier = Modifier.width(24.dp))
            Text(
                text = "${formatDuration(totalDurationSeconds)} Mins.",
                color = ITubeColors.PrimaryText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Light,
                modifier = Modifier.weight(1f)
            )
            Row(
                modifier = Modifier
                    .clickable(enabled = songCount > 0, onClick = onShuffleClick)
                    .padding(vertical = 6.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Shuffle",
                    color = ITubeColors.PrimaryText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Light
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = "Shuffle",
                    tint = Color.Black,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        HorizontalDivider(color = ITubeColors.LightDivider, thickness = 0.75.dp)
    }
}

/**
 * Recreates delete_layout.xml batch action bar shown in Edit mode.
 */
@Composable
fun EditBatchActionBar(
    allSelected: Boolean,
    selectedCount: Int,
    onToggleSelectAll: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDelete: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().background(ITubeColors.LightBottomBar)) {
        HorizontalDivider(color = ITubeColors.LightDivider, thickness = 1.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (allSelected) "Deselect All" else "Select All",
                color = ITubeColors.AppBlue,
                fontSize = 14.sp,
                modifier = Modifier
                    .clickable(onClick = onToggleSelectAll)
                    .padding(8.dp)
            )
            Text(
                text = "Add To Playlist",
                color = if (selectedCount > 0) ITubeColors.AppBlue else ITubeColors.SecondaryText,
                fontSize = 14.sp,
                modifier = Modifier
                    .clickable(enabled = selectedCount > 0, onClick = onAddToPlaylist)
                    .padding(8.dp)
            )
            Text(
                text = "Delete ($selectedCount)",
                color = if (selectedCount > 0) ITubeColors.CachedRed else ITubeColors.SecondaryText,
                fontSize = 14.sp,
                modifier = Modifier
                    .clickable(enabled = selectedCount > 0, onClick = onDelete)
                    .padding(8.dp)
            )
        }
    }
}
