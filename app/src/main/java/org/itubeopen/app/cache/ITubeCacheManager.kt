package org.itubeopen.app.cache

import android.content.Context
import android.net.Uri
import android.os.StatFs
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.itubeopen.app.data.db.ITubeDao
import java.io.File
import java.io.InterruptedIOException
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class CacheCompletionEvent(
    val videoId: String,
    val cacheKey: String,
    val cachedBytes: Long,
    val totalBytes: Long
)

data class ActiveCacheProgress(
    val videoId: String,
    val cachedBytes: Long,
    val totalBytes: Long,
    val bytesPerSecond: Long = 0L
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (cachedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * High-speed persistent media cache manager replacing iTube 3.8.10's local Socket proxy.
 * Uses AndroidX Media3 SimpleCache stored in filesDir/media_cache with format-scoped stable keys
 * ("videoId:quality"), parallel multi-range chunked CacheWriters (up to 6 concurrent 1.5 MB
 * range workers to bypass single-stream pacing), and zero-network offline playback.
 */
@OptIn(UnstableApi::class)
class ITubeCacheManager(
    context: Context,
    private val okHttpClient: OkHttpClient,
    private val dao: ITubeDao
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val cacheDir: File = File(appContext.filesDir, "media_cache").apply { mkdirs() }
    private val dbProvider = StandaloneDatabaseProvider(appContext)

    val simpleCache: SimpleCache = SimpleCache(
        cacheDir,
        NoOpCacheEvictor(),
        dbProvider
    )

    private val activeCacheJobs = ConcurrentHashMap<String, Job>()
    private val activeWriters = ConcurrentHashMap<String, MutableList<CacheWriter>>()
    private val trackSemaphore = Semaphore(permits = 2)

    private val _cacheEvents = MutableSharedFlow<CacheCompletionEvent>(extraBufferCapacity = 16)
    val cacheEvents: SharedFlow<CacheCompletionEvent> = _cacheEvents.asSharedFlow()

    private val _activeProgress = MutableStateFlow<Map<String, ActiveCacheProgress>>(emptyMap())
    val activeProgress: StateFlow<Map<String, ActiveCacheProgress>> = _activeProgress.asStateFlow()

    private val _totalCacheBytes = MutableStateFlow(0L)
    val totalCacheBytes: StateFlow<Long> = _totalCacheBytes.asStateFlow()

    private val cacheListener = object : Cache.Listener {
        override fun onSpanAdded(cache: Cache, span: CacheSpan) {
            _totalCacheBytes.value = simpleCache.cacheSpace
            checkCompletion(span.key)
        }

        override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
            _totalCacheBytes.value = simpleCache.cacheSpace
        }

        override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
            // No-op: avoids spawning coroutines on cached reads
        }
    }

    init {
        _totalCacheBytes.value = simpleCache.cacheSpace
        reconcileCacheWithDatabase()
    }

    fun cacheKeyFor(videoId: String, quality: String): String = "$videoId:$quality"

    fun hasEnoughDiskSpace(
        maxCacheSizeMb: Long = 2048L,
        minFreeBytes: Long = 50L * 1024L * 1024L
    ): Boolean {
        val withinQuota = simpleCache.cacheSpace < maxCacheSizeMb * 1024L * 1024L
        if (!withinQuota) return false
        return try {
            val stat = StatFs(cacheDir.absolutePath)
            stat.availableBytes >= minFreeBytes
        } catch (_: Exception) {
            true
        }
    }

    private fun createUpstreamFactory(): DataSource.Factory =
        OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent(USER_AGENT)

    /**
     * Read-only cache-first DataSource for ExoPlayer playback.
     * CacheWriter workers are the sole writers to SimpleCache so playback and caching never fight over locks.
     */
    fun createPlaybackDataSourceFactory(): DataSource.Factory {
        return CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(createUpstreamFactory())
            .setCacheWriteDataSinkFactory(null)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /**
     * Dedicated writer CacheDataSource factory with FLAG_BLOCK_ON_CACHE for parallel CacheWriters.
     */
    private fun createWriterDataSourceFactory(): CacheDataSource.Factory {
        return CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(createUpstreamFactory())
            .setCacheWriteDataSinkFactory(
                CacheDataSink.Factory()
                    .setCache(simpleCache)
                    .setFragmentSize(CHUNK_SIZE_BYTES)
            )
            .setFlags(CacheDataSource.FLAG_BLOCK_ON_CACHE or CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /**
     * Strictly offline cache-only DataSource factory (upstream = null).
     */
    fun createOfflineOnlyDataSourceFactory(): DataSource.Factory {
        return CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(null)
            .setCacheWriteDataSinkFactory(null)
            .setFlags(CacheDataSource.FLAG_BLOCK_ON_CACHE)
    }

    fun isFullyCached(cacheKey: String): Boolean {
        if (cacheKey.isBlank()) return false
        val contentLength = ContentMetadata.getContentLength(simpleCache.getContentMetadata(cacheKey))
        if (contentLength <= 0L || contentLength == C.LENGTH_UNSET.toLong()) {
            return false
        }
        return simpleCache.isCached(cacheKey, 0L, contentLength)
    }

    fun findFullyCachedKey(videoId: String, preferredQuality: String): String? {
        val preferredKey = cacheKeyFor(videoId, preferredQuality)
        if (isFullyCached(preferredKey)) return preferredKey
        val prefix = "$videoId:"
        return simpleCache.keys.firstOrNull { key ->
            (key == videoId || key.startsWith(prefix)) && isFullyCached(key)
        }
    }

    /**
     * Probes total content length via a tiny 1-byte Range GET (compatible with googlevideo.com
     * and CDNs that reject HEAD requests). Returns total bytes if Range is supported, else -1L.
     */
    private fun probeRangeContentLength(streamUrl: String): Long {
        return try {
            val req = Request.Builder()
                .url(streamUrl)
                .header("User-Agent", USER_AGENT)
                .header("Range", "bytes=0-0")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (resp.code == 206) {
                    val contentRange = resp.header("Content-Range") ?: return -1L
                    // Format: "bytes 0-0/12345678"
                    val total = contentRange.substringAfter("/", "").toLongOrNull() ?: -1L
                    if (total > 0L) total else -1L
                } else {
                    -1L
                }
            }
        } catch (_: Exception) {
            -1L
        }
    }

    /**
     * Caches a progressive stream at high speed using parallel 1.5 MB byte-range CacheWriters
     * (up to 6 concurrent connections) directly into Media3 SimpleCache.
     */
    fun startBackgroundCaching(
        videoId: String,
        quality: String,
        streamUrl: String,
        maxCacheSizeMb: Long = 2048L
    ) {
        val cacheKey = cacheKeyFor(videoId, quality)
        if (isFullyCached(cacheKey)) {
            checkCompletion(cacheKey)
            return
        }
        if (!hasEnoughDiskSpace(maxCacheSizeMb)) return
        if (activeCacheJobs[cacheKey]?.isActive == true) return

        val job = scope.launch {
            trackSemaphore.withPermit {
                if (isFullyCached(cacheKey)) {
                    checkCompletion(cacheKey)
                    return@withPermit
                }

                val writersList = Collections.synchronizedList(mutableListOf<CacheWriter>())
                activeWriters[cacheKey] = writersList
                simpleCache.addListener(cacheKey, cacheListener)

                val startTimeMs = System.currentTimeMillis()
                val lastReportedPercent = AtomicInteger(-1)

                try {
                    val totalLength = probeRangeContentLength(streamUrl)
                    val uri = Uri.parse(streamUrl)

                    if (totalLength > CHUNK_SIZE_BYTES) {
                        // Record total content length upfront so SimpleCache knows exact completion boundary
                        val mutations = ContentMetadataMutations()
                        ContentMetadataMutations.setContentLength(mutations, totalLength)
                        simpleCache.applyContentMetadataMutations(cacheKey, mutations)

                        val ranges = buildList {
                            var offset = 0L
                            while (offset < totalLength) {
                                val len = minOf(CHUNK_SIZE_BYTES, totalLength - offset)
                                add(offset to len)
                                offset += len
                            }
                        }

                        val totalCachedAtomic = AtomicLong(
                            simpleCache.getCachedBytes(cacheKey, 0L, totalLength).coerceAtLeast(0L)
                        )
                        val chunkSemaphore = Semaphore(permits = PARALLEL_CHUNKS)

                        coroutineScope {
                            ranges.map { (offset, chunkLen) ->
                                async(Dispatchers.IO) {
                                    chunkSemaphore.withPermit {
                                        if (simpleCache.isCached(cacheKey, offset, chunkLen)) {
                                            return@withPermit
                                        }
                                        if (!hasEnoughDiskSpace(maxCacheSizeMb)) {
                                            return@withPermit
                                        }
                                        val ds = createWriterDataSourceFactory().createDataSource()
                                        val spec = DataSpec.Builder()
                                            .setUri(uri)
                                            .setPosition(offset)
                                            .setLength(chunkLen)
                                            .setKey(cacheKey)
                                            .build()

                                        var prevChunkBytes = 0L
                                        var writerRef: CacheWriter? = null
                                        val writer = CacheWriter(
                                            ds,
                                            spec,
                                            ByteArray(IO_BUFFER_BYTES)
                                        ) { _, bytesCached, _ ->
                                            if (!hasEnoughDiskSpace(maxCacheSizeMb)) {
                                                writerRef?.cancel()
                                                return@CacheWriter
                                            }
                                            val delta = (bytesCached - prevChunkBytes).coerceAtLeast(0L)
                                            prevChunkBytes = bytesCached
                                            val agg = totalCachedAtomic.addAndGet(delta).coerceAtMost(totalLength)
                                            val pct = ((agg * 100L) / totalLength).toInt().coerceIn(0, 100)
                                            if (pct != lastReportedPercent.getAndSet(pct)) {
                                                val elapsedSec = ((System.currentTimeMillis() - startTimeMs) / 1000.0)
                                                    .coerceAtLeast(0.25)
                                                val speed = (agg / elapsedSec).toLong()
                                                _activeProgress.update { map ->
                                                    map + (videoId to ActiveCacheProgress(videoId, agg, totalLength, speed))
                                                }
                                            }
                                        }
                                        writerRef = writer
                                        writersList.add(writer)
                                        writer.cache()
                                    }
                                }
                            }.awaitAll()
                        }
                    } else {
                        // Small file or range-unsupported server: single-stream 256 KB buffered CacheWriter
                        val ds = createWriterDataSourceFactory().createDataSource()
                        val spec = DataSpec.Builder()
                            .setUri(uri)
                            .setKey(cacheKey)
                            .build()

                        var writerRef: CacheWriter? = null
                        val writer = CacheWriter(
                            ds,
                            spec,
                            ByteArray(IO_BUFFER_BYTES)
                        ) { requestLength, bytesCached, _ ->
                            if (!hasEnoughDiskSpace(maxCacheSizeMb)) {
                                writerRef?.cancel()
                                return@CacheWriter
                            }
                            if (requestLength > 0L) {
                                val pct = ((bytesCached * 100L) / requestLength).toInt().coerceIn(0, 100)
                                if (pct != lastReportedPercent.getAndSet(pct)) {
                                    val elapsedSec = ((System.currentTimeMillis() - startTimeMs) / 1000.0)
                                        .coerceAtLeast(0.25)
                                    val speed = (bytesCached / elapsedSec).toLong()
                                    _activeProgress.update { map ->
                                        map + (videoId to ActiveCacheProgress(videoId, bytesCached, requestLength, speed))
                                    }
                                }
                            }
                        }
                        writerRef = writer
                        writersList.add(writer)
                        writer.cache()
                    }

                    _totalCacheBytes.value = simpleCache.cacheSpace
                    checkCompletion(cacheKey)
                } catch (e: CancellationException) {
                    writersList.toList().forEach { it.cancel() }
                    throw e
                } catch (_: InterruptedIOException) {
                    // Cancelled cleanly
                } catch (_: Exception) {
                    // Degrade gracefully
                } finally {
                    activeWriters.remove(cacheKey)
                    runCatching { simpleCache.removeListener(cacheKey, cacheListener) }
                    _activeProgress.update { map -> map - videoId }
                    activeCacheJobs.remove(cacheKey)
                }
            }
        }
        activeCacheJobs[cacheKey] = job
    }

    fun getTotalCacheSizeBytes(): Long = simpleCache.cacheSpace

    fun removeCachedVideo(videoId: String) {
        scope.launch {
            val prefix = "$videoId:"
            val keysToRemove = (simpleCache.keys + activeCacheJobs.keys)
                .filter { it == videoId || it.startsWith(prefix) }
                .distinct()

            for (key in keysToRemove) {
                activeWriters.remove(key)?.toList()?.forEach { it.cancel() }
                activeCacheJobs.remove(key)?.cancelAndJoin()
                runCatching { simpleCache.removeResource(key) }
            }
            _totalCacheBytes.value = simpleCache.cacheSpace
            dao.updateCacheStatus(
                videoId = videoId,
                isCached = false,
                cacheKey = videoId,
                cachedBytes = 0L,
                totalBytes = 0L,
                quality = "360p",
                cachedAt = 0L
            )
        }
    }

    suspend fun clearAllCachedFiles() {
        val allWriters = activeWriters.values.flatMap { it.toList() }
        activeWriters.clear()
        allWriters.forEach { it.cancel() }

        val jobs = activeCacheJobs.values.toList()
        activeCacheJobs.clear()
        jobs.forEach { it.cancelAndJoin() }

        _activeProgress.value = emptyMap()

        val keys = simpleCache.keys.toList()
        for (key in keys) {
            runCatching { simpleCache.removeResource(key) }
        }
        _totalCacheBytes.value = simpleCache.cacheSpace
        dao.clearAllCacheFlags()
    }

    fun checkCompletion(cacheKey: String) {
        if (cacheKey.isBlank()) return
        val contentLength = ContentMetadata.getContentLength(simpleCache.getContentMetadata(cacheKey))
        if (contentLength <= 0L || contentLength == C.LENGTH_UNSET.toLong()) return
        if (!simpleCache.isCached(cacheKey, 0L, contentLength)) return

        val videoId = cacheKey.substringBefore(":")
        val quality = cacheKey.substringAfter(":", "360p")
        scope.launch {
            val existing = dao.getVideo(videoId)
            if (existing != null && (!existing.isCached || existing.cacheKey != cacheKey)) {
                dao.updateCacheStatus(
                    videoId = videoId,
                    isCached = true,
                    cacheKey = cacheKey,
                    cachedBytes = contentLength,
                    totalBytes = contentLength,
                    quality = quality
                )
                _cacheEvents.tryEmit(CacheCompletionEvent(videoId, cacheKey, contentLength, contentLength))
            }
        }
    }

    private fun reconcileCacheWithDatabase() {
        scope.launch {
            val dbCachedKeys = dao.getAllCachedKeys()
            for (key in dbCachedKeys) {
                if (!isFullyCached(key)) {
                    val videoId = key.substringBefore(":")
                    dao.updateCacheStatus(
                        videoId = videoId,
                        isCached = false,
                        cacheKey = videoId,
                        cachedBytes = 0L,
                        totalBytes = 0L,
                        quality = "360p",
                        cachedAt = 0L
                    )
                }
            }
            _totalCacheBytes.value = simpleCache.cacheSpace
        }
    }

    fun release() {
        activeWriters.values.flatMap { it.toList() }.forEach { it.cancel() }
        activeWriters.clear()
        activeCacheJobs.values.forEach { it.cancel() }
        activeCacheJobs.clear()
        scope.cancel()
        runCatching { simpleCache.release() }
    }

    companion object {
        private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36"
        private const val CHUNK_SIZE_BYTES = 1536L * 1024L // 1.5 MB per parallel range chunk
        private const val IO_BUFFER_BYTES = 256 * 1024     // 256 KB read buffer per worker
        private const val PARALLEL_CHUNKS = 6              // 6 parallel connections

        fun offlinePlaceholderUri(cacheKey: String): Uri =
            Uri.parse("itube://offline/${Uri.encode(cacheKey)}")
    }
}
