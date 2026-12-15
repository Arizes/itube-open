package org.itubeopen.app.data.media

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.itubeopen.app.data.prefs.VideoQuality
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as NpRequest
import org.schabi.newpipe.extractor.downloader.Response as NpResponse
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.concurrent.atomic.AtomicBoolean

class OkHttpNewPipeDownloader(private val client: OkHttpClient) : Downloader() {
    override fun execute(request: NpRequest): NpResponse {
        val method = request.httpMethod()
        val url = request.url()
        val bodyBytes = request.dataToSend()
        val requestBody = bodyBytes?.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())

        val builder = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            )

        for ((headerName, values) in request.headers()) {
            builder.removeHeader(headerName)
            for (v in values) {
                builder.addHeader(headerName, v)
            }
        }

        when (method.uppercase()) {
            "POST" -> builder.post(requestBody ?: ByteArray(0).toRequestBody(null))
            "HEAD" -> builder.head()
            else -> builder.get()
        }

        client.newCall(builder.build()).execute().use { response ->
            if (response.code == 429) {
                throw ReCaptchaException("reCaptcha Challenge requested", url)
            }
            val bodyString = response.body?.string()
            val latestUrl = response.request.url.toString()
            return NpResponse(
                response.code,
                response.message,
                response.headers.toMultimap(),
                bodyString,
                latestUrl
            )
        }
    }
}

class NewPipeMediaProvider(private val client: OkHttpClient) {

    private val initialized = AtomicBoolean(false)

    private fun ensureInit() {
        if (initialized.compareAndSet(false, true)) {
            NewPipe.init(OkHttpNewPipeDownloader(client))
        }
    }

    suspend fun getSuggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        ensureInit()
        try {
            ServiceList.YouTube.suggestionExtractor.suggestionList(query).take(8)
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun searchVideos(query: String, sortByViews: Boolean = false): List<MediaTrack> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            ensureInit()
            val service = ServiceList.YouTube
            val qh = service.searchQHFactory.fromQuery(query, listOf("videos"), "")
            val info = SearchInfo.getInfo(service, qh)
            val tracks = info.relatedItems.filterIsInstance<StreamInfoItem>().mapNotNull { it.toMediaTrack() }
            if (sortByViews) tracks.sortedByDescending { it.viewCount } else tracks
        }

    suspend fun searchPlaylists(query: String): List<RemotePlaylistResult> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            ensureInit()
            val service = ServiceList.YouTube
            val qh = service.searchQHFactory.fromQuery(query, listOf("playlists"), "")
            val info = SearchInfo.getInfo(service, qh)
            info.relatedItems.filterIsInstance<PlaylistInfoItem>().map { item ->
                RemotePlaylistResult(
                    playlistId = extractId(item.url),
                    name = item.name.orEmpty(),
                    uploader = item.uploaderName.orEmpty(),
                    url = item.url.orEmpty(),
                    thumbnailUrl = item.thumbnails.lastOrNull()?.url.orEmpty(),
                    streamCount = item.streamCount
                )
            }
        }

    suspend fun searchChannels(query: String): List<ChannelResult> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            ensureInit()
            val service = ServiceList.YouTube
            val qh = service.searchQHFactory.fromQuery(query, listOf("channels"), "")
            val info = SearchInfo.getInfo(service, qh)
            info.relatedItems.filterIsInstance<ChannelInfoItem>().map { item ->
                ChannelResult(
                    channelId = extractId(item.url),
                    name = item.name.orEmpty(),
                    url = item.url.orEmpty(),
                    thumbnailUrl = item.thumbnails.lastOrNull()?.url.orEmpty(),
                    subscriberCount = item.subscriberCount
                )
            }
        }

    suspend fun getPlaylistTracks(playlistUrl: String): List<MediaTrack> =
        withContext(Dispatchers.IO) {
            ensureInit()
            val info = PlaylistInfo.getInfo(ServiceList.YouTube, playlistUrl)
            info.relatedItems.filterIsInstance<StreamInfoItem>().mapNotNull { it.toMediaTrack() }
        }

    suspend fun getChannelTracks(channelUrl: String): List<MediaTrack> =
        withContext(Dispatchers.IO) {
            ensureInit()
            val channelInfo = ChannelInfo.getInfo(ServiceList.YouTube, channelUrl)
            val videosTab = channelInfo.tabs.firstOrNull() ?: return@withContext emptyList()
            val tabInfo = ChannelTabInfo.getInfo(ServiceList.YouTube, videosTab)
            tabInfo.relatedItems.filterIsInstance<StreamInfoItem>().mapNotNull { it.toMediaTrack() }
        }

    suspend fun resolveStream(
        videoIdOrUrl: String,
        preferredQuality: VideoQuality
    ): ResolvedStream = withContext(Dispatchers.IO) {
        ensureInit()
        val url = if (videoIdOrUrl.startsWith("http")) {
            videoIdOrUrl
        } else {
            "https://www.youtube.com/watch?v=$videoIdOrUrl"
        }

        val info = StreamInfo.getInfo(ServiceList.YouTube, url)

        val bestAudio = info.audioStreams
            .filter { !it.content.isNullOrBlank() && it.isUrl }
            .maxByOrNull { it.averageBitrate }

        val optionsByHeight = linkedMapOf<Int, StreamOption>()

        // 1. Progressive muxed video+audio streams (ideal for single-file caching)
        info.videoStreams
            .filter { !it.content.isNullOrBlank() && it.isUrl }
            .forEach { vs ->
                val h = parseHeight(vs.resolution)
                optionsByHeight[h] = StreamOption(
                    label = "${h}p",
                    height = h,
                    videoUrl = vs.content,
                    audioUrl = null,
                    isMuxed = true
                )
            }

        // 2. Adaptive high-res video-only streams (480p, 720p, 1080p, 1440p, 2160p) paired with bestAudio
        if (bestAudio != null) {
            info.videoOnlyStreams
                .filter { !it.content.isNullOrBlank() && it.isUrl }
                .sortedByDescending { it.bitrate }
                .forEach { vs ->
                    val h = parseHeight(vs.resolution)
                    if (h !in optionsByHeight) {
                        optionsByHeight[h] = StreamOption(
                            label = "${h}p",
                            height = h,
                            videoUrl = vs.content,
                            audioUrl = bestAudio.content,
                            isMuxed = false
                        )
                    }
                }
        }

        val sortedOptions = optionsByHeight.values.sortedBy { it.height }
        val chosenOption = sortedOptions
            .minByOrNull { kotlin.math.abs(it.height - preferredQuality.maxHeight) }

        val streamUrl = chosenOption?.videoUrl
            ?: bestAudio?.content
            ?: info.hlsUrl
            ?: throw IllegalStateException("No playable stream found for $videoIdOrUrl")

        val qualityLabel = chosenOption?.label ?: "audio"
        val mimeType = "video/mp4"
        val related = info.relatedItems
            .filterIsInstance<StreamInfoItem>()
            .mapNotNull { it.toMediaTrack() }
            .take(15)

        ResolvedStream(
            videoId = info.id.ifBlank { extractVideoId(url) },
            streamUrl = streamUrl,
            audioUrl = chosenOption?.audioUrl,
            isMuxed = chosenOption?.isMuxed ?: true,
            qualityLabel = qualityLabel,
            mimeType = mimeType,
            title = info.name.orEmpty(),
            author = info.uploaderName.orEmpty(),
            thumbnailUrl = info.thumbnails.lastOrNull()?.url.orEmpty(),
            durationSeconds = info.duration.coerceAtLeast(0L),
            viewCount = info.viewCount.coerceAtLeast(0L),
            availableQualities = sortedOptions,
            relatedTracks = related
        )
    }

    private fun StreamInfoItem.toMediaTrack(): MediaTrack? {
        val url = this.url ?: return null
        val vid = extractVideoId(url)
        if (vid.isBlank()) return null
        return MediaTrack(
            videoId = vid,
            title = name.orEmpty(),
            author = uploaderName.orEmpty(),
            channelId = uploaderUrl.orEmpty(),
            thumbnailUrl = thumbnails.lastOrNull()?.url.orEmpty(),
            durationSeconds = duration.coerceAtLeast(0L),
            viewCount = viewCount.coerceAtLeast(0L),
            sourceUrl = url
        )
    }

    companion object {
        fun extractVideoId(urlOrId: String): String {
            if (!urlOrId.contains("/") && !urlOrId.contains("?")) return urlOrId.trim()
            val vMatch = Regex("[?&]v=([a-zA-Z0-9_-]{6,})").find(urlOrId)
            if (vMatch != null) return vMatch.groupValues[1]
            val shortMatch = Regex("youtu\\.be/([a-zA-Z0-9_-]{6,})").find(urlOrId)
            if (shortMatch != null) return shortMatch.groupValues[1]
            val embedMatch = Regex("/(?:embed|shorts|v)/([a-zA-Z0-9_-]{6,})").find(urlOrId)
            if (embedMatch != null) return embedMatch.groupValues[1]
            return urlOrId.hashCode().toUInt().toString(16)
        }

        private fun extractId(url: String?): String {
            if (url.isNullOrBlank()) return ""
            return url.substringAfterLast("/").substringAfter("list=").substringBefore("&")
        }

        private fun parseHeight(resolution: String?): Int {
            if (resolution.isNullOrBlank()) return 360
            return Regex("(\\d+)").find(resolution)?.groupValues?.get(1)?.toIntOrNull() ?: 360
        }
    }
}
