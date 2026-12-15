package org.itubeopen.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ITubeDao {

    // --- Videos & History ---
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertVideoIfAbsent(video: VideoEntity): Long

    @Query("SELECT * FROM videos WHERE video_id = :videoId")
    suspend fun getVideo(videoId: String): VideoEntity?

    @Query("SELECT * FROM videos WHERE video_id = :videoId")
    fun observeVideo(videoId: String): Flow<VideoEntity?>

    @Query("SELECT * FROM videos WHERE is_in_history = 1 ORDER BY history_order DESC")
    fun observeHistoryRecent(): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE is_in_history = 1 ORDER BY LOWER(title) ASC")
    fun observeHistoryAlphabetical(): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE is_favorite = 1 ORDER BY favorite_order DESC")
    fun observeFavorites(): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE is_cached = 1 ORDER BY cached_at DESC")
    fun observeCachedVideos(): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE source_url LIKE 'file://%'")
    suspend fun getAllImportedLocalVideos(): List<VideoEntity>

    @Query("SELECT COALESCE(SUM(cached_bytes), 0) FROM videos WHERE is_cached = 1")
    fun observeTotalCachedBytes(): Flow<Long>

    @Query(
        """
        UPDATE videos SET
            title = CASE WHEN :title != '' THEN :title ELSE title END,
            author = CASE WHEN :author != '' THEN :author ELSE author END,
            thumbnail_url = CASE WHEN :thumbnailUrl != '' THEN :thumbnailUrl ELSE thumbnail_url END,
            duration_seconds = CASE WHEN :durationSeconds > 0 THEN :durationSeconds ELSE duration_seconds END,
            view_count = CASE WHEN :viewCount > 0 THEN :viewCount ELSE view_count END,
            source_url = CASE WHEN :sourceUrl != '' THEN :sourceUrl ELSE source_url END,
            is_in_history = 1,
            history_order = :timestamp,
            play_count = play_count + 1
        WHERE video_id = :videoId
        """
    )
    suspend fun markPlayedInHistory(
        videoId: String,
        title: String,
        author: String,
        thumbnailUrl: String,
        durationSeconds: Long,
        viewCount: Long,
        sourceUrl: String,
        timestamp: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE videos SET
            title = CASE WHEN :title != '' THEN :title ELSE title END,
            author = CASE WHEN :author != '' THEN :author ELSE author END,
            thumbnail_url = CASE WHEN :thumbnailUrl != '' THEN :thumbnailUrl ELSE thumbnail_url END,
            duration_seconds = CASE WHEN :durationSeconds > 0 THEN :durationSeconds ELSE duration_seconds END,
            view_count = CASE WHEN :viewCount > 0 THEN :viewCount ELSE view_count END
        WHERE video_id = :videoId
        """
    )
    suspend fun updateVideoMetadata(
        videoId: String,
        title: String,
        author: String,
        thumbnailUrl: String,
        durationSeconds: Long,
        viewCount: Long
    )

    @Transaction
    suspend fun upsertAndMarkHistory(video: VideoEntity, timestamp: Long = System.currentTimeMillis()) {
        val inserted = insertVideoIfAbsent(
            video.copy(isInHistory = true, historyOrder = timestamp, playCount = 1)
        )
        if (inserted == -1L) {
            markPlayedInHistory(
                videoId = video.videoId,
                title = video.title,
                author = video.author,
                thumbnailUrl = video.thumbnailUrl,
                durationSeconds = video.durationSeconds,
                viewCount = video.viewCount,
                sourceUrl = video.sourceUrl,
                timestamp = timestamp
            )
        }
    }

    @Query("UPDATE videos SET is_favorite = :favorite, favorite_order = :order WHERE video_id = :videoId")
    suspend fun setFavorite(videoId: String, favorite: Boolean, order: Long = System.currentTimeMillis())

    @Query("UPDATE videos SET is_in_history = 0 WHERE video_id IN (:videoIds)")
    suspend fun removeFromHistory(videoIds: List<String>)

    @Query("UPDATE videos SET is_in_history = 0")
    suspend fun clearAllHistory()

    @Query("UPDATE videos SET is_favorite = 0")
    suspend fun clearAllFavorites()

    // --- Cache Status ---
    @Query(
        """
        UPDATE videos SET
            is_cached = :isCached,
            cache_key = :cacheKey,
            cached_bytes = :cachedBytes,
            total_bytes = :totalBytes,
            cached_quality = :quality,
            cached_at = :cachedAt
        WHERE video_id = :videoId
        """
    )
    suspend fun updateCacheStatus(
        videoId: String,
        isCached: Boolean,
        cacheKey: String,
        cachedBytes: Long,
        totalBytes: Long,
        quality: String,
        cachedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE videos SET is_cached = 0, cached_bytes = 0, total_bytes = 0, cached_at = 0")
    suspend fun clearAllCacheFlags()

    @Query("SELECT cache_key FROM videos WHERE is_cached = 1")
    suspend fun getAllCachedKeys(): List<String>

    // --- Playlists ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET title = :title WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, title: String)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Query(
        """
        SELECT p.id, p.title, p.type, p.created_at,
               COUNT(pv.video_id) AS video_count,
               (SELECT v.thumbnail_url FROM playlist_videos pv2
                INNER JOIN videos v ON v.video_id = pv2.video_id
                WHERE pv2.playlist_id = p.id
                ORDER BY pv2.position ASC, pv2.added_at ASC LIMIT 1) AS cover_thumbnail
        FROM playlists p
        LEFT JOIN playlist_videos pv ON pv.playlist_id = p.id
        GROUP BY p.id
        ORDER BY p.created_at DESC
        """
    )
    fun observePlaylistsWithCounts(): Flow<List<PlaylistWithCount>>

    @Query(
        """
        SELECT v.* FROM videos v
        INNER JOIN playlist_videos pv ON pv.video_id = v.video_id
        WHERE pv.playlist_id = :playlistId
        ORDER BY pv.position ASC, pv.added_at ASC
        """
    )
    fun observePlaylistVideos(playlistId: Long): Flow<List<VideoEntity>>

    @Query(
        """
        SELECT v.* FROM videos v
        INNER JOIN playlist_videos pv ON pv.video_id = v.video_id
        WHERE pv.playlist_id = :playlistId
        ORDER BY LOWER(v.title) ASC
        """
    )
    fun observePlaylistVideosAlphabetical(playlistId: Long): Flow<List<VideoEntity>>

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_videos WHERE playlist_id = :playlistId")
    suspend fun getNextPlaylistPosition(playlistId: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addVideoToPlaylist(crossRef: PlaylistVideoCrossRef)

    @Query("DELETE FROM playlist_videos WHERE playlist_id = :playlistId AND video_id IN (:videoIds)")
    suspend fun removeVideosFromPlaylist(playlistId: Long, videoIds: List<String>)

    @Transaction
    suspend fun ensureAndAddVideoToPlaylist(playlistId: Long, video: VideoEntity) {
        insertVideoIfAbsent(video)
        val pos = getNextPlaylistPosition(playlistId)
        addVideoToPlaylist(PlaylistVideoCrossRef(playlistId = playlistId, videoId = video.videoId, position = pos))
    }

    // --- Search History ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSearchQuery(entry: SearchHistoryEntity)

    @Query("SELECT * FROM search_history ORDER BY searched_at DESC LIMIT 30")
    fun observeSearchHistory(): Flow<List<SearchHistoryEntity>>

    @Query("DELETE FROM search_history")
    suspend fun clearSearchHistory()
}
