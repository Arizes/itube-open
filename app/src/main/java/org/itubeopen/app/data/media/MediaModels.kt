package org.itubeopen.app.data.media

import org.itubeopen.app.data.db.VideoEntity

enum class SearchFilter(val label: String) {
    RELEVANCE("Relevance"),
    PLAYLISTS("Playlists"),
    CHANNELS("Channels"),
    VIEW_COUNT("View Count")
}

data class MediaTrack(
    val videoId: String,
    val title: String,
    val author: String,
    val channelId: String = "",
    val thumbnailUrl: String = "",
    val durationSeconds: Long = 0L,
    val viewCount: Long = 0L,
    val sourceUrl: String = "",
    val isCached: Boolean = false
) {
    fun toEntity(): VideoEntity = VideoEntity(
        videoId = videoId,
        title = title,
        author = author,
        channelId = channelId,
        thumbnailUrl = thumbnailUrl,
        durationSeconds = durationSeconds,
        viewCount = viewCount,
        sourceUrl = sourceUrl,
        isCached = isCached,
        cacheKey = videoId
    )
}

fun VideoEntity.toTrack(): MediaTrack = MediaTrack(
    videoId = videoId,
    title = title,
    author = author,
    channelId = channelId,
    thumbnailUrl = thumbnailUrl,
    durationSeconds = durationSeconds,
    viewCount = viewCount,
    sourceUrl = sourceUrl,
    isCached = isCached
)

data class ChannelResult(
    val channelId: String,
    val name: String,
    val url: String,
    val thumbnailUrl: String,
    val subscriberCount: Long
)

data class RemotePlaylistResult(
    val playlistId: String,
    val name: String,
    val uploader: String,
    val url: String,
    val thumbnailUrl: String,
    val streamCount: Long
)

data class StreamOption(
    val label: String,
    val height: Int,
    val videoUrl: String,
    val audioUrl: String? = null,
    val isMuxed: Boolean = true
)

data class ResolvedStream(
    val videoId: String,
    val streamUrl: String,
    val audioUrl: String? = null,
    val isMuxed: Boolean = true,
    val qualityLabel: String,
    val mimeType: String,
    val title: String,
    val author: String,
    val thumbnailUrl: String,
    val durationSeconds: Long,
    val viewCount: Long,
    val availableQualities: List<StreamOption> = emptyList(),
    val relatedTracks: List<MediaTrack> = emptyList()
)

data class ChartEntry(
    val rank: Int,
    val title: String,
    val artist: String,
    val artworkUrl: String
)

data class MusicGenre(
    val id: String,
    val name: String,
    val itunesGenreId: Int?,
    val accentStart: Long,
    val accentEnd: Long
)

object ITubeGenres {
    // Exact 12 Music Stories genres from iTube 3.8.10
    val all: List<MusicGenre> = listOf(
        MusicGenre("new_music", "New Music", null, 0xFF1E88E5, 0xFF8E24AA),
        MusicGenre("electronic", "Electronic", 7, 0xFF263238, 0xFF00ACC1),
        MusicGenre("dance", "Dance", 17, 0xFFAD1457, 0xFFFF7043),
        MusicGenre("rock", "Rock", 21, 0xFF4E342E, 0xFFFFA000),
        MusicGenre("hip_hop", "Hip Hop", 18, 0xFF283593, 0xFFEC407A),
        MusicGenre("metal", "Metal", 1153, 0xFF212121, 0xFF546E7A),
        MusicGenre("latino", "Latino", 12, 0xFFD84315, 0xFFFFCA28),
        MusicGenre("pop", "Pop", 14, 0xFF1565C0, 0xFF42A5F5),
        MusicGenre("alternative", "Alternative", 20, 0xFF2E7D32, 0xFF66BB6A),
        MusicGenre("country", "Country", 6, 0xFF8D6E63, 0xFFFFB74D),
        MusicGenre("indie", "Indie", 1004, 0xFF6A1B9A, 0xFF26C6DA),
        MusicGenre("chillout", "Chillout", 1056, 0xFFE65100, 0xFFFFD54F)
    )
}

fun formatDuration(seconds: Long): String {
    if (seconds <= 0L) return "00:00"
    val hrs = seconds / 3600
    val mins = (seconds % 3600) / 60
    val secs = seconds % 60
    return if (hrs > 0) {
        String.format("%02d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format("%02d:%02d", mins, secs)
    }
}

fun formatDurationMs(ms: Long): String = formatDuration((ms / 1000L).coerceAtLeast(0L))

fun formatViews(views: Long): String {
    if (views <= 0L) return ""
    return String.format("%,d", views)
}
