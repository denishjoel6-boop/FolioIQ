package com.example.core

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID

data class ImportedPdf(
    val filename: String,
    val storageKey: String,
    val localFileName: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val sha256Hash: String
)

class PdfStorageManager(private val context: Context) {

    private val pdfsDir: File by lazy {
        File(context.applicationContext.filesDir, "pdfs").apply { mkdirs() }
    }

    private val thumbnailCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private val renderMutex = Mutex()

    suspend fun importPdf(uri: Uri, maxBytes: Long): Result<ImportedPdf> = withContext(Dispatchers.IO) {
        var destination: File? = null
        try {
            val resolver = context.applicationContext.contentResolver
            val displayName = resolveDisplayName(uri)
            val safeName = FormatUtils.sanitizePdfFilename(displayName)
            val localFileName = "${UUID.randomUUID()}.pdf"
            val storageKey = "pdfs/$localFileName"
            val destFile = File(pdfsDir, localFileName)
            destination = destFile

            val digest = MessageDigest.getInstance("SHA-256")
            var totalBytes = 0L
            val header = ByteArray(5)
            var headerRead = 0

            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        if (headerRead < 5) {
                            val toCopy = minOf(5 - headerRead, read)
                            System.arraycopy(buffer, 0, header, headerRead, toCopy)
                            headerRead += toCopy
                        }
                        totalBytes += read
                        if (totalBytes > maxBytes) {
                            destination.delete()
                            return@withContext Result.failure(
                                IllegalArgumentException(
                                    "File exceeds your ${FormatUtils.formatFileSize(maxBytes)} upload limit."
                                )
                            )
                        }
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                    }
                }
            } ?: return@withContext Result.failure(IllegalStateException("Could not open selected file."))

            // Validate actual PDF magic bytes (%PDF-) rather than trusting extension alone
            val magic = String(header, 0, headerRead, Charsets.US_ASCII)
            if (!magic.startsWith("%PDF-")) {
                destination.delete()
                return@withContext Result.failure(
                    IllegalArgumentException("Invalid file content. Only genuine PDF documents are allowed.")
                )
            }

            val pageCount = readPageCount(destination)
            if (pageCount <= 0) {
                destination.delete()
                return@withContext Result.failure(
                    IllegalArgumentException("This PDF appears corrupted or password-locked.")
                )
            }

            val hashHex = digest.digest().joinToString("") { "%02x".format(it) }
            Result.success(
                ImportedPdf(
                    filename = safeName,
                    storageKey = storageKey,
                    localFileName = localFileName,
                    fileSizeBytes = totalBytes,
                    pageCount = pageCount,
                    sha256Hash = hashHex
                )
            )
        } catch (e: CancellationException) {
            destination?.delete()
            throw e
        } catch (e: Exception) {
            destination?.delete()
            Result.failure(e)
        }
    }

    fun getFile(localFileName: String?): File? {
        if (localFileName.isNullOrBlank()) return null
        val sanitized = File(localFileName).name
        val file = File(pdfsDir, sanitized)
        return if (file.exists() && file.length() > 0) file else null
    }

    fun fileExists(localFileName: String?): Boolean = getFile(localFileName) != null

    suspend fun listCachedFileNames(): Set<String> = withContext(Dispatchers.IO) {
        pdfsDir.listFiles()
            ?.asSequence()
            ?.filter { it.isFile && it.length() > 0L && it.name.endsWith(".pdf", ignoreCase = true) }
            ?.map { it.name }
            ?.toSet()
            .orEmpty()
    }

    suspend fun deleteLocalFile(localFileName: String?) = withContext(Dispatchers.IO) {
        getFile(localFileName)?.let { file ->
            file.delete()
            evictCacheFor(file.name)
        }
    }

    fun createTempDownloadFile(): File = File(pdfsDir, "dl_${UUID.randomUUID()}.tmp")

    suspend fun commitDownloadedPdf(tempFile: File, preferredLocalName: String?): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                if (!tempFile.exists() || tempFile.length() <= 5L) {
                    tempFile.delete()
                    return@withContext Result.failure(IllegalStateException("Downloaded file is empty."))
                }
                val header = ByteArray(5)
                tempFile.inputStream().use { it.read(header) }
                if (!String(header, Charsets.US_ASCII).startsWith("%PDF-")) {
                    tempFile.delete()
                    return@withContext Result.failure(IllegalStateException("Downloaded content is not a valid PDF."))
                }
                val finalName = preferredLocalName
                    ?.takeIf { it.isNotBlank() }
                    ?.let { File(it).name }
                    ?.takeIf { it.endsWith(".pdf", ignoreCase = true) }
                    ?: "${UUID.randomUUID()}.pdf"
                val dest = File(pdfsDir, finalName)
                if (dest.exists()) dest.delete()
                if (!tempFile.renameTo(dest)) {
                    tempFile.copyTo(dest, overwrite = true)
                    tempFile.delete()
                }
                evictCacheFor(finalName)
                Result.success(finalName)
            } catch (e: CancellationException) {
                tempFile.delete()
                throw e
            } catch (e: Exception) {
                tempFile.delete()
                Result.failure(e)
            }
        }

    suspend fun exportPdfToUri(localFileName: String?, destinationUri: Uri): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val source = getFile(localFileName)
                    ?: return@withContext Result.failure(IllegalStateException("PDF file is not available on this device."))
                val resolver = context.applicationContext.contentResolver
                resolver.openOutputStream(destinationUri)?.use { output ->
                    source.inputStream().use { input ->
                        input.copyTo(output)
                    }
                } ?: return@withContext Result.failure(IllegalStateException("Could not open destination for export."))
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    fun createShareIntent(localFileName: String?, filename: String): Intent? {
        val file = getFile(localFileName) ?: return null
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, filename)
            putExtra(Intent.EXTRA_TITLE, filename)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    suspend fun readPageCount(file: File): Int = withContext(Dispatchers.IO) {
        renderMutex.withLock {
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            try {
                pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(pfd)
                renderer.pageCount
            } catch (_: Exception) {
                0
            } finally {
                try { renderer?.close() } catch (_: Exception) {}
                try { pfd?.close() } catch (_: Exception) {}
            }
        }
    }

    suspend fun renderThumbnail(localFileName: String?, targetWidthPx: Int = 360): Bitmap? =
        withContext(Dispatchers.IO) {
            val file = getFile(localFileName) ?: return@withContext null
            val cacheKey = "${file.name}_thumb_$targetWidthPx"
            thumbnailCache.get(cacheKey)?.let { if (!it.isRecycled) return@withContext it }
            val bmp = renderPageBitmap(file, 0, targetWidthPx) ?: return@withContext null
            thumbnailCache.put(cacheKey, bmp)
            bmp
        }

    suspend fun renderPage(localFileName: String?, pageIndex: Int, targetWidthPx: Int = 1280): Bitmap? =
        withContext(Dispatchers.IO) {
            val file = getFile(localFileName) ?: return@withContext null
            renderPageBitmap(file, pageIndex, targetWidthPx)
        }

    suspend fun readBytesForAi(localFileName: String?, maxInlineBytes: Int = 8 * 1024 * 1024): ByteArray? =
        withContext(Dispatchers.IO) {
            val file = getFile(localFileName) ?: return@withContext null
            if (file.length() in 1..maxInlineBytes) {
                try {
                    file.readBytes()
                } catch (_: OutOfMemoryError) {
                    null
                }
            } else {
                null
            }
        }

    suspend fun renderSampledPagesForAi(localFileName: String?, maxPages: Int = 6): List<Pair<Int, Bitmap>> =
        withContext(Dispatchers.IO) {
            val file = getFile(localFileName) ?: return@withContext emptyList()
            val totalPages = readPageCount(file)
            if (totalPages <= 0) return@withContext emptyList()
            val indices = if (totalPages <= maxPages) {
                (0 until totalPages).toList()
            } else {
                val step = (totalPages - 1).toDouble() / (maxPages - 1)
                (0 until maxPages).map { (it * step).toInt().coerceIn(0, totalPages - 1) }.distinct()
            }
            indices.mapNotNull { idx ->
                val bmp = renderPageBitmap(file, idx, 896)
                if (bmp != null) (idx + 1) to bmp else null
            }
        }

    suspend fun compressBitmapBytes(bitmap: Bitmap): ByteArray = withContext(Dispatchers.Default) {
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 78, out)
            out.toByteArray()
        }
    }

    private suspend fun renderPageBitmap(file: File, pageIndex: Int, targetWidthPx: Int): Bitmap? =
        renderMutex.withLock {
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            var page: PdfRenderer.Page? = null
            try {
                pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(pfd)
                if (pageIndex < 0 || pageIndex >= renderer.pageCount) return@withLock null
                page = renderer.openPage(pageIndex)
                val aspect = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.414f
                val width = targetWidthPx.coerceIn(180, 1920)
                val height = (width * aspect).toInt().coerceIn(180, 2800)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            } catch (_: Exception) {
                null
            } finally {
                try { page?.close() } catch (_: Exception) {}
                try { renderer?.close() } catch (_: Exception) {}
                try { pfd?.close() } catch (_: Exception) {}
            }
        }

    private fun resolveDisplayName(uri: Uri): String {
        return try {
            context.applicationContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            } ?: "Document.pdf"
        } catch (_: Exception) {
            "Document.pdf"
        }
    }

    private fun evictCacheFor(prefix: String) {
        thumbnailCache.snapshot().keys
            .filter { it.startsWith(prefix) }
            .forEach { thumbnailCache.remove(it) }
    }
}
