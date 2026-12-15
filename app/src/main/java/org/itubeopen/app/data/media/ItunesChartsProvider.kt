package org.itubeopen.app.data.media

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale

class ItunesChartsProvider(private val client: OkHttpClient) {

    suspend fun fetchTopSongs(genre: MusicGenre, limit: Int = 50): List<ChartEntry> =
        withContext(Dispatchers.IO) {
            val cc = Locale.getDefault().country.lowercase(Locale.US).ifBlank { "us" }
            val url = if (genre.itunesGenreId == null) {
                "https://itunes.apple.com/$cc/rss/topsongs/limit=$limit/json"
            } else {
                "https://itunes.apple.com/$cc/rss/topsongs/limit=$limit/genre=${genre.itunesGenreId}/json"
            }

            val body = fetchJson(url)
                ?: fetchJson(
                    if (genre.itunesGenreId == null) {
                        "https://itunes.apple.com/us/rss/topsongs/limit=$limit/json"
                    } else {
                        "https://itunes.apple.com/us/rss/topsongs/limit=$limit/genre=${genre.itunesGenreId}/json"
                    }
                )
                ?: return@withContext emptyList()

            parseEntries(body)
        }

    private fun fetchJson(url: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "iTubeOpen/3.8.10")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseEntries(json: String): List<ChartEntry> {
        val result = mutableListOf<ChartEntry>()
        try {
            val root = JSONObject(json)
            val feed = root.optJSONObject("feed") ?: return emptyList()
            val entries = feed.optJSONArray("entry") ?: return emptyList()
            for (i in 0 until entries.length()) {
                val item = entries.optJSONObject(i) ?: continue
                val title = item.optJSONObject("im:name")?.optString("label").orEmpty()
                val artist = item.optJSONObject("im:artist")?.optString("label").orEmpty()
                val images = item.optJSONArray("im:image")
                var artwork = ""
                if (images != null && images.length() > 0) {
                    artwork = images.optJSONObject(images.length() - 1)
                        ?.optString("label")
                        .orEmpty()
                        .replace("170x170bb", "300x300bb")
                }
                if (title.isNotBlank()) {
                    result.add(
                        ChartEntry(
                            rank = i + 1,
                            title = title,
                            artist = artist,
                            artworkUrl = artwork
                        )
                    )
                }
            }
        } catch (_: Exception) {
            // Return whatever parsed cleanly
        }
        return result
    }
}
