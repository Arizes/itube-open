package org.itubeopen.app

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.itubeopen.app.data.db.ITubeDatabase
import org.itubeopen.app.data.db.PlaylistEntity
import org.itubeopen.app.data.db.VideoEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class ITubeDatabaseTest {

    private lateinit var db: ITubeDatabase

    @Before
    fun setup() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, ITubeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `upsertAndMarkHistory preserves cached status and increments playCount`() = runTest {
        val dao = db.dao()
        val video = VideoEntity(
            videoId = "abc12345",
            title = "Shallow",
            author = "Lady Gaga",
            durationSeconds = 237,
            viewCount = 1_000_000
        )

        dao.upsertAndMarkHistory(video, timestamp = 1000L)
        dao.updateCacheStatus(
            videoId = "abc12345",
            isCached = true,
            cacheKey = "abc12345:360p",
            cachedBytes = 12_000_000L,
            totalBytes = 12_000_000L,
            quality = "360p"
        )

        // Playing again must NOT wipe isCached or reset playCount
        dao.upsertAndMarkHistory(video, timestamp = 2000L)
        val stored = dao.getVideo("abc12345")!!
        assertTrue(stored.isCached)
        assertEquals(2, stored.playCount)
        assertEquals(2000L, stored.historyOrder)
    }

    @Test
    fun `clearAllCacheFlags preserves history and playlists`() = runTest {
        val dao = db.dao()
        val v1 = VideoEntity(videoId = "v1", title = "Zeta", author = "A", durationSeconds = 180)
        val v2 = VideoEntity(videoId = "v2", title = "Alpha", author = "B", durationSeconds = 200)
        dao.upsertAndMarkHistory(v1, timestamp = 100L)
        dao.upsertAndMarkHistory(v2, timestamp = 200L)
        dao.updateCacheStatus("v1", true, "v1:360p", 5000, 5000, "360p")

        val plId = dao.insertPlaylist(PlaylistEntity(title = "Road Trip"))
        dao.ensureAndAddVideoToPlaylist(plId, v1)
        dao.ensureAndAddVideoToPlaylist(plId, v2)

        dao.clearAllCacheFlags()

        val historyAlpha = dao.observeHistoryAlphabetical().first()
        assertEquals(listOf("Alpha", "Zeta"), historyAlpha.map { it.title })
        assertFalse(historyAlpha.any { it.isCached })

        val playlistSongs = dao.observePlaylistVideos(plId).first()
        assertEquals(2, playlistSongs.size)
    }
}
