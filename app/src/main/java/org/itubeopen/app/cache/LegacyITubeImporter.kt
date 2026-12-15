package org.itubeopen.app.cache

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.itubeopen.app.data.db.ITubeDao
import org.itubeopen.app.data.db.VideoEntity
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

data class LegacyImportResult(
    val importedCount: Int,
    val skippedCount: Int
)

private data class OEmbedMetadata(
    val title: String,
    val author: String,
    val thumbnailUrl: String
)

/**
 * Automatically discovers, imports, and enriches cached videos from legacy iTube / PlayTube folders.
 * - Detects 11-char YouTube Video ID filenames (e.g. "-6NGAQ6UOyg.mp4", "41QFL4QB3NE~2.mp4")
 * - Resolves real original song titles, artists, and thumbnails via YouTube's fast public oEmbed API
 * - Falls back to extracting a real local video frame JPEG (at 3s) via MediaMetadataRetriever
 *   so every imported video has a crisp preview even if deleted from YouTube or offline.
 */
class LegacyITubeImporter(
    private val context: Context,
    private val dao: ITubeDao,
    private val okHttpClient: OkHttpClient
) {
    private val appContext = context.applicationContext
    private val importedDir: File = File(appContext.filesDir, "imported_media").apply { mkdirs() }
    private val thumbsDir: File = File(appContext.filesDir, "imported_thumbs").apply { mkdirs() }

    /**
     * Silent startup scan of legacy iTube / PlayTube directories (safe on Android 8-15).
     */
    suspend fun autoScanLegacyDirectories(): LegacyImportResult = withContext(Dispatchers.IO) {
        val extRoot = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
            ?: return@withContext LegacyImportResult(0, 0)

        val candidateDirs = listOf(
            File(extRoot, "iTube"),
            File(extRoot, ".iTube"),
            File(extRoot, "PlayTube"),
            File(extRoot, ".PlayTube"),
            File(extRoot, "RedPlayTube"),
            File(extRoot, "Download/iTube"),
            File(extRoot, "Download/PlayTube"),
            File(extRoot, "Music/iTube"),
            File(extRoot, "Movies/iTube"),
            File(extRoot, "Android/data/com.itube.colorseverywhere/files"),
            File(extRoot, "Android/data/com.itube.colorseverywhere/cache")
        )

        var imported = 0
        var skipped = 0
        for (dir in candidateDirs) {
            if (!dir.exists() || !dir.isDirectory || !dir.canRead()) continue
            val files = dir.walkTopDown().maxDepth(3).filter { it.isFile && it.length() > 16 * 1024L }
            for (file in files) {
                if (!isSupportedMediaFile(file.name) && !hasMp4MagicHeader(file)) continue
                val res = importLocalFile(file)
                if (res) imported++ else skipped++
            }
        }
        LegacyImportResult(imported, skipped)
    }

    /**
     * Enriches already-imported legacy videos in Room whose titles are still raw 11-char YouTube IDs
     * (like "-6NGAQ6UOyg" or "41QFL4QB3NE~2") or whose thumbnails are blank.
     * Runs 8 concurrent oEmbed lookups + local video frame extraction so existing imports fix themselves!
     */
    suspend fun enrichExistingImportedVideos(): Int = withContext(Dispatchers.IO) {
        val imported = dao.getAllImportedLocalVideos()
        val needsWork = imported.filter { video ->
            extractYouTubeIdFromName(video.title) != null || video.thumbnailUrl.isBlank()
        }
        if (needsWork.isEmpty()) return@withContext 0

        val sem = Semaphore(permits = 8)
        var updatedCount = 0

        coroutineScope {
            needsWork.map { video ->
                async(Dispatchers.IO) {
                    sem.withPermit {
                        val ytId = extractYouTubeIdFromName(video.title)
                            ?: extractYouTubeIdFromName(video.videoId)

                        var newTitle = video.title
                        var newAuthor = video.author
                        var newThumb = video.thumbnailUrl
                        var newDuration = video.durationSeconds

                        if (ytId != null) {
                            val oembed = fetchYouTubeOEmbed(ytId)
                            if (oembed != null) {
                                newTitle = oembed.title
                                newAuthor = oembed.author
                                newThumb = oembed.thumbnailUrl
                            } else if (newThumb.isBlank()) {
                                newThumb = "https://i.ytimg.com/vi/$ytId/hqdefault.jpg"
                            }
                        }

                        // If still no thumbnail (or offline/deleted video), extract a real video frame!
                        val localPath = runCatching { Uri.parse(video.sourceUrl).path }.getOrNull()
                        val localFile = localPath?.let { File(it) }
                        if (localFile != null && localFile.exists()) {
                            if (newThumb.isBlank() || (ytId != null && newTitle == video.title)) {
                                extractLocalFrameThumb(video.videoId, localFile)?.let { thumbUri ->
                                    if (newThumb.isBlank() || newTitle == video.title) {
                                        newThumb = thumbUri
                                    }
                                }
                            }
                            if (newDuration <= 0L) {
                                newDuration = extractDurationSeconds(localFile)
                            }
                        }

                        if (newTitle != video.title ||
                            newAuthor != video.author ||
                            newThumb != video.thumbnailUrl ||
                            newDuration != video.durationSeconds
                        ) {
                            dao.updateVideoMetadata(
                                videoId = video.videoId,
                                title = newTitle,
                                author = newAuthor,
                                thumbnailUrl = newThumb,
                                durationSeconds = newDuration,
                                viewCount = video.viewCount
                            )
                            true
                        } else {
                            false
                        }
                    }
                }
            }.awaitAll().count { it }.also { updatedCount = it }
        }
        updatedCount
    }

    /**
     * Imports cached videos from a folder picked via ACTION_OPEN_DOCUMENT_TREE (works on all Android versions).
     */
    suspend fun importFromDocumentTree(treeUri: Uri): LegacyImportResult = withContext(Dispatchers.IO) {
        val resolver = appContext.contentResolver
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootDocId)

        var imported = 0
        var skipped = 0

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )

        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val docId = cursor.getString(0) ?: continue
                val name = cursor.getString(1) ?: "Legacy Video"
                val mime = cursor.getString(2) ?: ""
                val size = cursor.getLong(3)

                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                if (size in 1L..16384L) continue

                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                val looksLikeMedia = mime.startsWith("video/") ||
                    mime.startsWith("audio/") ||
                    isSupportedMediaFile(name) ||
                    runCatching {
                        resolver.openInputStream(docUri)?.use { hasMp4MagicHeader(it) } ?: false
                    }.getOrDefault(false)

                if (!looksLikeMedia) continue

                val ytId = extractYouTubeIdFromName(name)
                val videoId = ytId ?: stableLegacyId(name, size)
                val existing = dao.getVideo(videoId)
                if (existing != null && existing.isCached) {
                    skipped++
                    continue
                }

                val ext = name.substringAfterLast(".", "mp4").lowercase().takeIf { it.length in 2..4 } ?: "mp4"
                val destFile = File(importedDir, "$videoId.$ext")
                val copied = runCatching {
                    resolver.openInputStream(docUri)?.use { input ->
                        destFile.outputStream().use { output ->
                            input.copyTo(output, bufferSize = 64 * 1024)
                        }
                    }
                    destFile.exists() && destFile.length() > 0L
                }.getOrDefault(false)

                if (copied) {
                    registerImportedFile(videoId, ytId, name, destFile)
                    imported++
                } else {
                    skipped++
                }
            }
        }
        // Enrich all newly imported items in parallel with real YouTube titles + thumbnails
        enrichExistingImportedVideos()
        LegacyImportResult(imported, skipped)
    }

    private suspend fun importLocalFile(sourceFile: File): Boolean {
        val ytId = extractYouTubeIdFromName(sourceFile.name)
        val videoId = ytId ?: stableLegacyId(sourceFile.name, sourceFile.length())
        val existing = dao.getVideo(videoId)
        if (existing != null && existing.isCached) return false

        val ext = sourceFile.extension.lowercase().ifBlank { "mp4" }
        val destFile = File(importedDir, "$videoId.$ext")
        if (!destFile.exists() || destFile.length() != sourceFile.length()) {
            val ok = runCatching {
                sourceFile.copyTo(destFile, overwrite = true)
                true
            }.getOrDefault(false)
            if (!ok) return false
        }
        registerImportedFile(videoId, ytId, sourceFile.name, destFile)
        return true
    }

    private suspend fun registerImportedFile(
        videoId: String,
        ytId: String?,
        originalName: String,
        localFile: File
    ) {
        var title = originalName.substringBeforeLast(".").ifBlank { "Legacy iTube Video" }
        var author = "Imported from PlayTube"
        var durationSec = 0L
        var thumbUrl = if (ytId != null) "https://i.ytimg.com/vi/$ytId/hqdefault.jpg" else ""

        runCatching {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(localFile.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() }?.let { title = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf { it.isNotBlank() }?.let { author = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.let { durationSec = (it / 1000L).coerceAtLeast(0L) }
            retriever.release()
        }

        // Extract a real video frame thumbnail immediately as offline-safe fallback
        if (thumbUrl.isBlank()) {
            thumbUrl = extractLocalFrameThumb(videoId, localFile).orEmpty()
        }

        val entity = VideoEntity(
            videoId = videoId,
            title = title,
            author = author,
            thumbnailUrl = thumbUrl,
            durationSeconds = durationSec,
            sourceUrl = Uri.fromFile(localFile).toString(),
            isInHistory = true,
            historyOrder = System.currentTimeMillis(),
            isCached = true,
            cacheKey = "local:$videoId",
            cachedBytes = localFile.length(),
            totalBytes = localFile.length(),
            cachedQuality = "Imported",
            cachedAt = System.currentTimeMillis()
        )
        dao.upsertAndMarkHistory(entity)
        dao.updateCacheStatus(
            videoId = videoId,
            isCached = true,
            cacheKey = "local:$videoId",
            cachedBytes = localFile.length(),
            totalBytes = localFile.length(),
            quality = "Imported"
        )
    }

    private fun fetchYouTubeOEmbed(videoId: String): OEmbedMetadata? {
        return try {
            val url = "https://www.youtube.com/oembed?url=https://www.youtube.com/watch?v=$videoId&format=json"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val json = JSONObject(body)
                val title = json.optString("title").trim()
                if (title.isBlank()) return null
                val author = json.optString("author_name").trim().ifBlank { "YouTube" }
                val thumb = json.optString("thumbnail_url").trim()
                    .ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }
                OEmbedMetadata(title = title, author = author, thumbnailUrl = thumb)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractLocalFrameThumb(videoId: String, localFile: File): String? {
        val thumbFile = File(thumbsDir, "${videoId.replace(Regex("[^a-zA-Z0-9_-]"), "_")}.jpg")
        if (thumbFile.exists() && thumbFile.length() > 1024L) {
            return Uri.fromFile(thumbFile).toString()
        }
        return runCatching {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(localFile.absolutePath)
            val bitmap = retriever.getFrameAtTime(3_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            retriever.release()
            if (bitmap != null) {
                FileOutputStream(thumbFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                }
                bitmap.recycle()
                Uri.fromFile(thumbFile).toString()
            } else {
                null
            }
        }.getOrNull()
    }

    private fun extractDurationSeconds(localFile: File): Long = runCatching {
        val retriever = MediaMetadataRetriever()
        retriever.setDataSource(localFile.absolutePath)
        val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        retriever.release()
        (ms / 1000L).coerceAtLeast(0L)
    }.getOrDefault(0L)

    private fun stableLegacyId(name: String, size: Long): String {
        val raw = "legacy_${name.lowercase()}_$size"
        return "legacy_" + raw.hashCode().toUInt().toString(16)
    }

    private fun isSupportedMediaFile(name: String): Boolean {
        val ext = name.substringAfterLast(".", "").lowercase()
        return ext in setOf("mp4", "m4a", "mp3", "webm", "3gp", "mkv", "aac")
    }

    private fun hasMp4MagicHeader(file: File): Boolean = runCatching {
        file.inputStream().use { hasMp4MagicHeader(it) }
    }.getOrDefault(false)

    private fun hasMp4MagicHeader(input: InputStream): Boolean {
        val buf = ByteArray(12)
        val read = input.read(buf)
        if (read < 8) return false
        return buf[4] == 'f'.code.toByte() &&
            buf[5] == 't'.code.toByte() &&
            buf[6] == 'y'.code.toByte() &&
            buf[7] == 'p'.code.toByte()
    }

    companion object {
        private val YT_ID_REGEX = Regex("^([a-zA-Z0-9_-]{11})(?:~\\d+)?$")

        /**
         * Extracts the 11-character YouTube Video ID from legacy PlayTube filenames such as
         * "-6NGAQ6UOyg.mp4", "41QFL4QB3NE~2.mp4", or raw IDs like "0Ksw4aQLdHQ".
         */
        fun extractYouTubeIdFromName(nameOrTitle: String): String? {
            val base = nameOrTitle.trim().substringBeforeLast(".")
            val match = YT_ID_REGEX.matchEntire(base) ?: return null
            val candidate = match.groupValues[1]
            // Avoid matching plain words without mixed case/digits/symbols
            if (candidate.all { it.isLetter() && it.isLowerCase() }) return null
            return candidate
        }
    }
}
