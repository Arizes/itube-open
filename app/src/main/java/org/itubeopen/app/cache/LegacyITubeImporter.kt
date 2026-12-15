package org.itubeopen.app.cache

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.itubeopen.app.data.db.ITubeDao
import org.itubeopen.app.data.db.VideoEntity
import java.io.File
import java.io.InputStream

data class LegacyImportResult(
    val importedCount: Int,
    val skippedCount: Int
)

/**
 * Automatically discovers and imports cached videos from legacy iTube / PlayTube installations.
 * Supports:
 * 1. Automatic startup scan of accessible legacy external directories (/iTube, /PlayTube, etc.)
 * 2. User-selected folder import via Android Storage Access Framework (Android 10-15 Scoped Storage)
 * 3. Standard media extensions (.mp4, .m4a, .mp3, .webm, .3gp, .mkv) AND extensionless MP4 cache
 *    files (detected via ISO BMFF 'ftyp' header magic bytes).
 */
class LegacyITubeImporter(
    private val context: Context,
    private val dao: ITubeDao
) {
    private val appContext = context.applicationContext
    private val importedDir: File = File(appContext.filesDir, "imported_media").apply { mkdirs() }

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

                val videoId = stableLegacyId(name, size)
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
                    registerImportedFile(videoId, name, destFile)
                    imported++
                } else {
                    skipped++
                }
            }
        }
        LegacyImportResult(imported, skipped)
    }

    private suspend fun importLocalFile(sourceFile: File): Boolean {
        val videoId = stableLegacyId(sourceFile.name, sourceFile.length())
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
        registerImportedFile(videoId, sourceFile.name, destFile)
        return true
    }

    private suspend fun registerImportedFile(videoId: String, originalName: String, localFile: File) {
        var title = originalName.substringBeforeLast(".").replace("_", " ").ifBlank { "Legacy iTube Video" }
        var author = "Imported from iTube"
        var durationSec = 0L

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

        val entity = VideoEntity(
            videoId = videoId,
            title = title,
            author = author,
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
        // ISO BMFF / MP4 signature: bytes 4..7 == "ftyp"
        return buf[4] == 'f'.code.toByte() &&
            buf[5] == 't'.code.toByte() &&
            buf[6] == 'y'.code.toByte() &&
            buf[7] == 'p'.code.toByte()
    }
}
