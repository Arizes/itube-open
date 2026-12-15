package org.itubeopen.app

import org.itubeopen.app.cache.LegacyITubeImporter
import org.itubeopen.app.data.media.ITubeGenres
import org.itubeopen.app.data.media.NewPipeMediaProvider
import org.itubeopen.app.data.media.formatDuration
import org.itubeopen.app.data.media.formatDurationMs
import org.itubeopen.app.data.media.formatViews
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaModelsTest {

    @Test
    fun `formatDuration formats mm_ss and hh_mm_ss accurately`() {
        assertEquals("00:00", formatDuration(0))
        assertEquals("00:00", formatDuration(-5))
        assertEquals("03:57", formatDuration(237))
        assertEquals("01:53:11", formatDuration(6791))
        assertEquals("00:21", formatDurationMs(21_400))
    }

    @Test
    fun `formatViews formats with thousands separators`() {
        assertEquals("", formatViews(0))
        assertEquals("244,949,046", formatViews(244_949_046))
    }

    @Test
    fun `extractVideoId handles standard watch, short, embed, and raw IDs`() {
        assertEquals("dQw4w9WgXcQ", NewPipeMediaProvider.extractVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", NewPipeMediaProvider.extractVideoId("https://youtu.be/dQw4w9WgXcQ?t=10"))
        assertEquals("dQw4w9WgXcQ", NewPipeMediaProvider.extractVideoId("https://www.youtube.com/shorts/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", NewPipeMediaProvider.extractVideoId("dQw4w9WgXcQ"))
    }

    @Test
    fun `ITubeGenres contains all 12 authentic Music Stories genres`() {
        assertEquals(12, ITubeGenres.all.size)
        val names = ITubeGenres.all.map { it.name }
        assertEquals(
            listOf(
                "New Music", "Electronic", "Dance",
                "Rock", "Hip Hop", "Metal",
                "Latino", "Pop", "Alternative",
                "Country", "Indie", "Chillout"
            ),
            names
        )
    }

    @Test
    fun `extractYouTubeIdFromName recognizes PlayTube ID filenames and duplicate suffixes`() {
        assertEquals("-6NGAQ6UOyg", LegacyITubeImporter.extractYouTubeIdFromName("-6NGAQ6UOyg.mp4"))
        assertEquals("41QFL4QB3NE", LegacyITubeImporter.extractYouTubeIdFromName("41QFL4QB3NE~2.mp4"))
        assertEquals("0Ksw4aQLdHQ", LegacyITubeImporter.extractYouTubeIdFromName("0Ksw4aQLdHQ"))
        assertEquals(null, LegacyITubeImporter.extractYouTubeIdFromName("My Favorite Song.mp4"))
    }
}
