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
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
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
import org.itubeopen.app.data.db.ITubeDao
import java.io.File
import java.io.InterruptedIOException
import java.util.concurrent.ConcurrentHashMap

data class CacheCompletionEvent(
    val videoId: String,
    val cacheKey: String,
    val cachedBytes: Long,
    val totalBytes: Long
)

data class ActiveCacheProgress(
    val videoId: String,
    val cachedBytes: Long,
    val totalBytes: Long
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (cachedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Persistent media cache manager replacing iTube 3.8.10's local Socket proxy.
 * Uses AndroidX Media3 SimpleCache stored in filesDir/media_cache with format-scoped stable keys
 * ("videoId:quality"), sole-writer CacheWriter jobs (no lock contention with ExoPlayer),
 * bounded concurrency, and zero-network offline playback.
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
    private val activeWriters = ConcurrentHashMap<String, CacheWriter>()
    private val writerSemaphore = Semaphore(permits = 2)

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
            // Intentionally no-op: avoids spawning coroutines on every cached read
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
            .setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")

    /**
     * Read-only cache-first DataSource for ExoPlayer playback.
     * CacheWriter is the sole writer to SimpleCache so playback and caching never fight over span locks.
     */
    fun createPlaybackDataSourceFactory(): DataSource.Factory {
        return CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(createUpstreamFactory())
            .setCacheWriteDataSinkFactory(null)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /**
     * Dedicated writer CacheDataSource factory with FLAG_BLOCK_ON_CACHE for CacheWriter.
     */
    private fun createWriterDataSourceFactory(): CacheDataSource.Factory {
        return CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(createUpstreamFactory())
            .setCacheWriteDataSinkFactory(
                CacheDataSink.Factory()
                    .setCache(simpleCache)
                    .setFragmentSize(CacheDataSink.DEFAULT_FRAGMENT_SIZE)
            )
            .setFlags(CacheDataSource.FLAG_BLOCK_ON_CACHE or CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /**
     * Strictly offline cache-only DataSource factory (upstream = null).
     * Guarantees instant offline playback without waiting for network timeouts.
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
     * Runs an explicit Media3 CacheWriter in the background (bounded by writerSemaphore)
     * so the full progressive stream reaches 100% cached status cleanly.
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
            writerSemaphore.withPermit {
                if (isFullyCached(cacheKey)) {
                    checkCompletion(cacheKey)
                    return@withPermit
                }

                simpleCache.addListener(cacheKey, cacheListener)
                var lastReportedPercent = -1
                var writerRef: CacheWriter? = null

                try {
                    val dataSource = createWriterDataSourceFactory().createDataSource()
                    val dataSpec = DataSpec.Builder()
                        .setUri(Uri.parse(streamUrl))
                        .setKey(cacheKey)
                        .build()

                    val writer = CacheWriter(
                        dataSource,
                        dataSpec,
                        ByteArray(64 * 1024)
                    ) { requestLength, bytesCached, _ ->
                        if (!hasEnoughDiskSpace(maxCacheSizeMb)) {
                            writerRef?.cancel()
                            return@CacheWriter
                        }
                        if (requestLength > 0L) {
                            val pct = ((bytesCached * 100L) / requestLength).toInt().coerceIn(0, 100)
                            if (pct != lastReportedPercent) {
                                lastReportedPercent = pct
                                _activeProgress.update { map ->
                                    map + (videoId to ActiveCacheProgress(videoId, bytesCached, requestLength))
                                }
                            }
                        }
                    }
                    writerRef = writer
                    activeWriters[cacheKey] = writer
                    writer.cache()
                    _totalCacheBytes.value = simpleCache.cacheSpace
                    checkCompletion(cacheKey)
                } catch (e: CancellationException) {
                    writerRef?.cancel()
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
                activeWriters.remove(key)?.cancel()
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

    /**
     * Deletes all cached media files while preserving song titles, history order, and playlists.
     * Cancels and joins all active CacheWriters before removing resources.
     */
    suspend fun clearAllCachedFiles() {
        val writers = activeWriters.values.toList()
        activeWriters.clear()
        writers.forEach { it.cancel() }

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
        activeWriters.values.forEach { it.cancel() }
        activeWriters.clear()
        activeCacheJobs.values.forEach { it.cancel() }
        activeCacheJobs.clear()
        scope.cancel()
        runCatching { simpleCache.release() }
    }

    companion object {
        fun offlinePlaceholderUri(cacheKey: String): Uri =
            Uri.parse("itube://offline/${Uri.encode(cacheKey)}")
    }
}
