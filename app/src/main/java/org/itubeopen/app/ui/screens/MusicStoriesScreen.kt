package org.itubeopen.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import org.itubeopen.app.data.media.ChartEntry
import org.itubeopen.app.data.media.ITubeGenres
import org.itubeopen.app.data.media.MusicGenre
import org.itubeopen.app.ui.ChartsUiState
import org.itubeopen.app.ui.components.FivePulseLoader
import org.itubeopen.app.ui.theme.ITubeColors

/**
 * Recreates trending_fragment.xml ("Music Stories") with the 3-column circular genre bubbles
 * and #C537EE -> #FF9A20 gradient story rings, drilling into TOP CHARTS.
 */
@Composable
fun MusicStoriesScreen(
    chartsState: ChartsUiState,
    onSelectGenre: (MusicGenre) -> Unit,
    onCloseChart: () -> Unit,
    onPlayChartEntry: (ChartEntry) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ITubeColors.LightBackground)
    ) {
        if (chartsState.selectedGenre != null) {
            // TOP CHARTS view
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .background(Color(0xFF333333))
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onCloseChart) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
                Text(
                    text = "TOP CHARTS — ${chartsState.selectedGenre.name.uppercase()}",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            when {
                chartsState.isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        FivePulseLoader()
                    }
                }
                chartsState.error != null -> {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = chartsState.error,
                            color = ITubeColors.MetaText,
                            fontSize = 15.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                else -> {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(chartsState.entries, key = { "${it.rank}_${it.title}" }) { entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPlayChartEntry(entry) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${entry.rank}",
                                    color = ITubeColors.AppBlue,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.width(30.dp),
                                    textAlign = TextAlign.Center
                                )
                                AsyncImage(
                                    model = entry.artworkUrl,
                                    contentDescription = entry.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(62.dp)
                                        .background(Color.Black)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.title,
                                        color = Color.Black,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = entry.artist,
                                        color = ITubeColors.MetaText,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Light,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            HorizontalDivider(color = ITubeColors.LightDivider, thickness = 0.5.dp)
                        }
                    }
                }
            }
            return
        }

        // Music Stories header (50dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .background(ITubeColors.LightBackground),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Music Stories",
                color = ITubeColors.PrimaryText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Light
            )
        }

        // 3-column circular genre grid matching trending_item_layout.xml
        val ringBrush = Brush.linearGradient(
            colors = listOf(ITubeColors.StoryRingStart, ITubeColors.StoryRingEnd)
        )

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(ITubeGenres.all, key = { it.id }) { genre ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(CircleShape)
                        .border(width = 2.5.dp, brush = ringBrush, shape = CircleShape)
                        .padding(4.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(Color(genre.accentStart), Color(genre.accentEnd))
                            )
                        )
                        .clickable { onSelectGenre(genre) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = genre.name,
                        style = TextStyle(
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            shadow = Shadow(
                                color = Color.Black,
                                offset = Offset(2f, 2f),
                                blurRadius = 4f
                            )
                        ),
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                }
            }
        }
    }
}
