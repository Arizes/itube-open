package org.itubeopen.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.itubeopen.app.data.db.PlaylistWithCount
import org.itubeopen.app.data.media.MediaTrack
import org.itubeopen.app.data.media.formatDuration
import org.itubeopen.app.data.media.formatViews
import org.itubeopen.app.data.prefs.SettingsState
import org.itubeopen.app.data.prefs.VideoQuality
import org.itubeopen.app.ui.theme.ITubeColors

@Composable
fun AddToPlaylistDialog(
    playlists: List<PlaylistWithCount>,
    onDismiss: () -> Unit,
    onSelectPlaylist: (Long) -> Unit,
    onCreateNewPlaylist: (String) -> Unit
) {
    var showNewField by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to iTube", fontWeight = FontWeight.Light, fontSize = 18.sp) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (showNewField) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Enter new playlist name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Text(
                        text = "+ New Playlist",
                        color = ITubeColors.AppBlue,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showNewField = true }
                            .padding(vertical = 10.dp)
                    )
                    HorizontalDivider(color = ITubeColors.LightDivider)
                    if (playlists.isEmpty()) {
                        Text(
                            text = "No Playlists yet",
                            color = ITubeColors.SecondaryText,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxWidth().height(200.dp)) {
                            items(playlists, key = { it.id }) { pl ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onSelectPlaylist(pl.id)
                                            onDismiss()
                                        }
                                        .padding(vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(pl.title, color = ITubeColors.PrimaryText, fontSize = 15.sp)
                                    Text("${pl.videoCount}", color = ITubeColors.SecondaryText, fontSize = 13.sp)
                                }
                                HorizontalDivider(color = ITubeColors.LightDivider, thickness = 0.5.dp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (showNewField) {
                TextButton(
                    onClick = {
                        if (newName.isNotBlank()) {
                            onCreateNewPlaylist(newName.trim())
                            onDismiss()
                        }
                    }
                ) { Text("OK", color = ITubeColors.AppBlue) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = ITubeColors.SecondaryText) }
        }
    )
}

@Composable
fun NewPlaylistDialog(
    title: String = "New Playlist",
    initialValue: String = "",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Light, fontSize = 18.sp) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = { Text("Enter new playlist name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (name.isNotBlank()) {
                        onConfirm(name.trim())
                        onDismiss()
                    }
                }
            ) { Text("OK", color = ITubeColors.AppBlue) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = ITubeColors.SecondaryText) }
        }
    )
}

@Composable
fun SleepTimerDialog(
    activeRemainingSeconds: Long,
    onDismiss: () -> Unit,
    onSetMinutes: (Int) -> Unit
) {
    var minutesText by remember { mutableStateOf("30") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sleep Timer", fontWeight = FontWeight.Light, fontSize = 22.sp) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (activeRemainingSeconds > 0L) {
                    Text(
                        text = "Active: ${formatDuration(activeRemainingSeconds)} remaining",
                        color = ITubeColors.AppBlue,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(15, 30, 45, 60).forEach { preset ->
                        TextButton(onClick = {
                            onSetMinutes(preset)
                            onDismiss()
                        }) {
                            Text("${preset}m", color = ITubeColors.AppBlue)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = minutesText,
                    onValueChange = { minutesText = it.filter { ch -> ch.isDigit() }.take(3) },
                    label = { Text("Minutes") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val mins = minutesText.toIntOrNull() ?: 0
                if (mins > 0) onSetMinutes(mins)
                onDismiss()
            }) { Text("OK", color = ITubeColors.AppBlue) }
        },
        dismissButton = {
            Row {
                if (activeRemainingSeconds > 0L) {
                    TextButton(onClick = {
                        onSetMinutes(0)
                        onDismiss()
                    }) { Text("Stop", color = ITubeColors.CachedRed) }
                }
                TextButton(onClick = onDismiss) { Text("Cancel", color = ITubeColors.SecondaryText) }
            }
        }
    )
}

@Composable
fun TrackInfoDialog(
    track: MediaTrack,
    onDismiss: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShare: () -> Unit,
    onRemoveCache: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(track.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Artist / Channel: ${track.author.ifBlank { "Unknown" }}", fontSize = 13.sp, color = ITubeColors.MetaText)
                Text("Duration: ${formatDuration(track.durationSeconds)}", fontSize = 13.sp, color = ITubeColors.MetaText)
                if (track.viewCount > 0L) {
                    Text("Views: ${formatViews(track.viewCount)}", fontSize = 13.sp, color = ITubeColors.MetaText)
                }
                Text(
                    text = if (track.isCached) "Status: Cached (Available Offline)" else "Status: Streaming",
                    fontSize = 13.sp,
                    color = if (track.isCached) ITubeColors.CachedRed else ITubeColors.MetaText
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                Text(
                    "Add To Playlist",
                    color = ITubeColors.AppBlue,
                    fontSize = 15.sp,
                    modifier = Modifier.fillMaxWidth().clickable { onDismiss(); onAddToPlaylist() }.padding(vertical = 6.dp)
                )
                Text(
                    "Toggle Favorite",
                    color = ITubeColors.AppBlue,
                    fontSize = 15.sp,
                    modifier = Modifier.fillMaxWidth().clickable { onDismiss(); onToggleFavorite() }.padding(vertical = 6.dp)
                )
                Text(
                    "Share song",
                    color = ITubeColors.AppBlue,
                    fontSize = 15.sp,
                    modifier = Modifier.fillMaxWidth().clickable { onDismiss(); onShare() }.padding(vertical = 6.dp)
                )
                if (track.isCached) {
                    Text(
                        "Delete cached copy",
                        color = ITubeColors.CachedRed,
                        fontSize = 15.sp,
                        modifier = Modifier.fillMaxWidth().clickable { onDismiss(); onRemoveCache() }.padding(vertical = 6.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = ITubeColors.SecondaryText) }
        }
    )
}

@Composable
fun SettingsDialog(
    settings: SettingsState,
    totalCacheBytes: Long,
    onDismiss: () -> Unit,
    onToggleCacheMode: (Boolean) -> Unit,
    onSelectQuality: (VideoQuality) -> Unit,
    onToggleOrientationLock: (Boolean) -> Unit,
    onDeleteCachedFiles: () -> Unit,
    onClearHistory: () -> Unit,
    onClearSearchHistory: () -> Unit,
    onClearFavorites: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onImportLegacyVideos: () -> Unit
) {
    var showDeleteCacheConfirm by remember { mutableStateOf(false) }

    if (showDeleteCacheConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteCacheConfirm = false },
            title = { Text("Delete confirmation") },
            text = {
                Text(
                    "Delete cached files will free space on your phone.\n" +
                        "Songs names, order and playlists won't be deleted but videos will not be available offline until cached again"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteCacheConfirm = false
                    onDeleteCachedFiles()
                }) { Text("Delete", color = ITubeColors.CachedRed) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteCacheConfirm = false }) {
                    Text("Cancel", color = ITubeColors.SecondaryText)
                }
            }
        )
    }

    val cacheMb = String.format("%.1f MB", totalCacheBytes / (1024.0 * 1024.0))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settings", fontWeight = FontWeight.Light, fontSize = 18.sp) },
        text = {
            LazyColumn(modifier = Modifier.fillMaxWidth().height(360.dp)) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Cache Mode", fontSize = 15.sp, color = ITubeColors.PrimaryText)
                            Text("Used: $cacheMb", fontSize = 12.sp, color = ITubeColors.MetaText)
                        }
                        Switch(
                            checked = settings.cacheModeEnabled,
                            onCheckedChange = onToggleCacheMode,
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = ITubeColors.AppBlue)
                        )
                    }
                    HorizontalDivider(color = ITubeColors.LightDivider, thickness = 0.5.dp)
                }

                item {
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Text("Default Video Quality", fontSize = 15.sp, color = ITubeColors.PrimaryText)
                        val rows = VideoQuality.entries.chunked(3)
                        rows.forEach { rowItems ->
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                rowItems.forEach { q ->
                                    val active = settings.preferredQuality == q
                                    TextButton(onClick = { onSelectQuality(q) }) {
                                        Text(
                                            text = q.label,
                                            color = if (active) ITubeColors.AppBlue else ITubeColors.SecondaryText,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                                        )
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = ITubeColors.LightDivider, thickness = 0.5.dp)
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Orientation lock", fontSize = 15.sp, color = ITubeColors.PrimaryText)
                        Switch(
                            checked = settings.orientationLocked,
                            onCheckedChange = onToggleOrientationLock,
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = ITubeColors.AppBlue)
                        )
                    }
                    HorizontalDivider(color = ITubeColors.LightDivider, thickness = 0.5.dp)
                }

                item {
                    SettingsActionRow("Import Legacy iTube Videos", ITubeColors.AppBlue) {
                        onDismiss()
                        onImportLegacyVideos()
                    }
                    SettingsActionRow("Sleep Timer", ITubeColors.PrimaryText) {
                        onDismiss()
                        onOpenSleepTimer()
                    }
                    SettingsActionRow("Delete Cached Files ($cacheMb)", ITubeColors.CachedRed) {
                        showDeleteCacheConfirm = true
                    }
                    SettingsActionRow("Clear Search History", ITubeColors.PrimaryText) {
                        onClearSearchHistory()
                    }
                    SettingsActionRow("Delete history", ITubeColors.PrimaryText) {
                        onClearHistory()
                    }
                    SettingsActionRow("Delete favorites", ITubeColors.PrimaryText) {
                        onClearFavorites()
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "iTube Open 3.8.10-open.1 (Clean-room Open Source)",
                        fontSize = 12.sp,
                        color = ITubeColors.SecondaryText
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("OK", color = ITubeColors.AppBlue) }
        }
    )
}

@Composable
private fun SettingsActionRow(label: String, color: Color, onClick: () -> Unit) {
    Text(
        text = label,
        color = color,
        fontSize = 15.sp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp)
    )
    HorizontalDivider(color = ITubeColors.LightDivider, thickness = 0.5.dp)
}

@Composable
fun ExitChoiceDialog(
    onDismiss: () -> Unit,
    onBackground: () -> Unit,
    onExit: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Please Select", fontWeight = FontWeight.Light, fontSize = 18.sp) },
        text = { Text("Continue playing in the background or exit iTube?") },
        confirmButton = {
            TextButton(onClick = onBackground) { Text("Background", color = ITubeColors.AppBlue) }
        },
        dismissButton = {
            TextButton(onClick = onExit) { Text("Exit", color = ITubeColors.CachedRed) }
        }
    )
}
