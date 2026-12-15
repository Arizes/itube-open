package org.itubeopen.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "videos")
data class VideoEntity(
    @PrimaryKey
    @ColumnInfo(name = "video_id")
    val videoId: String,
    val title: String,
    val author: String,
    @ColumnInfo(name = "channel_id")
    val channelId: String = "",
    @ColumnInfo(name = "thumbnail_url")
    val thumbnailUrl: String = "",
    @ColumnInfo(name = "duration_seconds")
    val durationSeconds: Long = 0L,
    @ColumnInfo(name = "view_count")
    val viewCount: Long = 0L,
    @ColumnInfo(name = "source_url")
    val sourceUrl: String = "",
    @ColumnInfo(name = "is_in_history")
    val isInHistory: Boolean = false,
    @ColumnInfo(name = "history_order")
    val historyOrder: Long = 0L,
    @ColumnInfo(name = "is_favorite")
    val isFavorite: Boolean = false,
    @ColumnInfo(name = "favorite_order")
    val favoriteOrder: Long = 0L,
    @ColumnInfo(name = "play_count")
    val playCount: Int = 0,
    @ColumnInfo(name = "is_cached")
    val isCached: Boolean = false,
    @ColumnInfo(name = "cache_key")
    val cacheKey: String = videoId,
    @ColumnInfo(name = "cached_bytes")
    val cachedBytes: Long = 0L,
    @ColumnInfo(name = "total_bytes")
    val totalBytes: Long = 0L,
    @ColumnInfo(name = "cached_quality")
    val cachedQuality: String = "360p",
    @ColumnInfo(name = "cached_at")
    val cachedAt: Long = 0L
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val type: String = TYPE_LOCAL,
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val TYPE_LOCAL = "LOCAL"
        const val TYPE_FAVORITES = "FAVORITES"
    }
}

@Entity(
    tableName = "playlist_videos",
    primaryKeys = ["playlist_id", "video_id"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlist_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = VideoEntity::class,
            parentColumns = ["video_id"],
            childColumns = ["video_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("video_id"), Index("playlist_id")]
)
data class PlaylistVideoCrossRef(
    @ColumnInfo(name = "playlist_id")
    val playlistId: Long,
    @ColumnInfo(name = "video_id")
    val videoId: String,
    val position: Int = 0,
    @ColumnInfo(name = "added_at")
    val addedAt: Long = System.currentTimeMillis()
)

data class PlaylistWithCount(
    val id: Long,
    val title: String,
    val type: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "video_count")
    val videoCount: Int,
    @ColumnInfo(name = "cover_thumbnail")
    val coverThumbnail: String?
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey
    val query: String,
    @ColumnInfo(name = "searched_at")
    val searchedAt: Long = System.currentTimeMillis()
)
