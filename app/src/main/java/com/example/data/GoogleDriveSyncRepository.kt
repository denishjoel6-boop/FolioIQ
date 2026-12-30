package com.example.data

import com.example.core.PdfStorageManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

class DriveAuthExpiredException : IOException("Cloud access token expired.")

data class LiveStorageQuota(
    val limitBytes: Long = DEFAULT_QUOTA_BYTES,
    val usageBytes: Long = 0L,
    val usageInTrashBytes: Long = 0L,
    val loadedFromCloud: Boolean = false
)

class GoogleDriveSyncRepository(
    private val pdfStorageManager: PdfStorageManager,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()
) {
    private val folderMutex = Mutex()

    @Volatile
    private var cachedFolderId: String? = null

    fun clearSession() {
        cachedFolderId = null
    }

    /**
     * Queries the signed-in user's real live cloud storage quota and total account usage.
     */
    suspend fun fetchStorageQuota(accessToken: String): Result<LiveStorageQuota> =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url("https://www.googleapis.com/drive/v3/about?fields=storageQuota(limit,usage,usageInDriveTrash)")
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()

                executeWithRetry {
                    client.newCall(request).execute().use { response ->
                        val bodyText = response.body?.string().orEmpty()
                        if (!response.isSuccessful) {
                            throw mapHttpError(response.code, bodyText, "read storage quota")
                        }
                        val q = JSONObject(bodyText).optJSONObject("storageQuota")
                            ?: throw IllegalStateException("Storage quota unavailable.")
                        val limit = q.optString("limit").toLongOrNull() ?: DEFAULT_QUOTA_BYTES
                        val usage = q.optString("usage").toLongOrNull() ?: 0L
                        val trash = q.optString("usageInDriveTrash").toLongOrNull() ?: 0L
                        LiveStorageQuota(
                            limitBytes = if (limit > 0L) limit else DEFAULT_QUOTA_BYTES,
                            usageBytes = usage.coerceAtLeast(0L),
                            usageInTrashBytes = trash.coerceAtLeast(0L),
                            loadedFromCloud = true
                        )
                    }
                }.let { Result.success(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Checks whether a previously uploaded cloud file still exists and is not trashed.
     */
    suspend fun cloudFileExists(accessToken: String, driveFileId: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            try {
                val encodedId = URLEncoder.encode(driveFileId, Charsets.UTF_8.name())
                val request = Request.Builder()
                    .url("https://www.googleapis.com/drive/v3/files/$encodedId?fields=id,trashed")
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()

                executeWithRetry {
                    client.newCall(request).execute().use { response ->
                        when {
                            response.code == 404 -> false
                            !response.isSuccessful -> {
                                val bodyText = response.body?.string().orEmpty()
                                throw mapHttpError(response.code, bodyText, "check file")
                            }
                            else -> {
                                val json = JSONObject(response.body?.string().orEmpty())
                                json.optString("id").isNotBlank() && !json.optBoolean("trashed", false)
                            }
                        }
                    }
                }.let { Result.success(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Uploads a local PDF to the user's dedicated FolioIQ folder.
     * Uses multipart/related for small PDFs (<= 5 MB) and resumable upload for larger PDFs
     * to improve reliability over mobile networks. Automatically recovers if the cached folder was removed.
     */
    suspend fun uploadPdf(
        accessToken: String,
        localFile: File,
        filename: String,
        sha256Hash: String?
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            if (!localFile.exists() || localFile.length() <= 0L) {
                return@withContext Result.failure(IllegalStateException("Local PDF file not found."))
            }
            var attempt = 0
            var uploadedId: String? = null
            while (uploadedId == null) {
                val folderId = ensureVaultFolder(accessToken)
                try {
                    uploadedId = if (localFile.length() > RESUMABLE_THRESHOLD_BYTES) {
                        uploadResumable(accessToken, folderId, localFile, filename, sha256Hash)
                    } else {
                        uploadMultipart(accessToken, folderId, localFile, filename, sha256Hash)
                    }
                } catch (e: FolderMissingException) {
                    if (attempt >= 1) throw e
                    cachedFolderId = null
                    attempt++
                }
            }
            Result.success(uploadedId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun uploadMultipart(
        accessToken: String,
        folderId: String,
        localFile: File,
        filename: String,
        sha256Hash: String?
    ): String {
        val boundary = "folioiq_${UUID.randomUUID().toString().replace("-", "")}"
        val metadataJson = buildUploadMetadataJson(folderId, filename, sha256Hash)

        val headerBytes = (
            "--$boundary\r\n" +
                "Content-Type: application/json; charset=UTF-8\r\n\r\n" +
                "$metadataJson\r\n" +
                "--$boundary\r\n" +
                "Content-Type: application/pdf\r\n\r\n"
            ).toByteArray(Charsets.UTF_8)
        val footerBytes = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)

        val streamingBody = object : RequestBody() {
            override fun contentType() = "multipart/related; boundary=$boundary".toMediaType()
            override fun contentLength(): Long =
                headerBytes.size.toLong() + localFile.length() + footerBytes.size.toLong()

            override fun writeTo(sink: BufferedSink) {
                sink.write(headerBytes)
                localFile.source().use { source ->
                    sink.writeAll(source)
                }
                sink.write(footerBytes)
            }
        }

        val request = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id")
            .header("Authorization", "Bearer $accessToken")
            .post(streamingBody)
            .build()

        return client.newCall(request).execute().use { response ->
            val bodyText = response.body?.string().orEmpty()
            if (response.code == 404) throw FolderMissingException()
            if (!response.isSuccessful) {
                throw mapHttpError(response.code, bodyText, "upload")
            }
            val fileId = JSONObject(bodyText).optString("id")
            if (fileId.isBlank()) {
                throw IllegalStateException("Cloud upload returned no file ID.")
            }
            fileId
        }
    }

    private suspend fun uploadResumable(
        accessToken: String,
        folderId: String,
        localFile: File,
        filename: String,
        sha256Hash: String?
    ): String {
        val metadataJson = buildUploadMetadataJson(folderId, filename, sha256Hash)
        val totalLength = localFile.length()

        val initBody = object : RequestBody() {
            override fun contentType() = "application/json; charset=UTF-8".toMediaType()
            override fun writeTo(sink: BufferedSink) {
                sink.writeUtf8(metadataJson)
            }
        }

        val initReq = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&fields=id")
            .header("Authorization", "Bearer $accessToken")
            .header("X-Upload-Content-Type", "application/pdf")
            .header("X-Upload-Content-Length", totalLength.toString())
            .post(initBody)
            .build()

        val sessionUri = executeWithRetry {
            client.newCall(initReq).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                if (response.code == 404) throw FolderMissingException()
                if (!response.isSuccessful) {
                    throw mapHttpError(response.code, bodyText, "start upload")
                }
                response.header("Location")?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Cloud upload session did not return a location URL.")
            }
        }

        val putBody = object : RequestBody() {
            override fun contentType() = "application/pdf".toMediaType()
            override fun contentLength(): Long = totalLength
            override fun writeTo(sink: BufferedSink) {
                localFile.source().use { source ->
                    sink.writeAll(source)
                }
            }
        }

        val putReq = Request.Builder()
            .url(sessionUri)
            .header("Authorization", "Bearer $accessToken")
            .header("Content-Range", "bytes 0-${totalLength - 1}/$totalLength")
            .put(putBody)
            .build()

        return executeWithRetry {
            client.newCall(putReq).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                if (response.code == 404) throw FolderMissingException()
                if (!response.isSuccessful) {
                    throw mapHttpError(response.code, bodyText, "upload")
                }
                val fileId = JSONObject(bodyText).optString("id")
                if (fileId.isBlank()) {
                    throw IllegalStateException("Cloud upload returned no file ID.")
                }
                fileId
            }
        }
    }

    private fun buildUploadMetadataJson(folderId: String, filename: String, sha256Hash: String?): String =
        JSONObject().apply {
            put("name", filename)
            put("mimeType", "application/pdf")
            put("parents", JSONArray().put(folderId))
            if (!sha256Hash.isNullOrBlank()) {
                put("appProperties", JSONObject().put("folioiq_sha256", sha256Hash))
            }
        }.toString()

    /**
     * Renames an existing cloud PDF so Drive stays in sync with renames performed inside FolioIQ.
     */
    suspend fun renameFile(
        accessToken: String,
        driveFileId: String,
        newFilename: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val encodedId = URLEncoder.encode(driveFileId, Charsets.UTF_8.name())
            val payload = JSONObject().put("name", newFilename).toString()
            val body = object : RequestBody() {
                override fun contentType() = "application/json; charset=UTF-8".toMediaType()
                override fun writeTo(sink: BufferedSink) {
                    sink.writeUtf8(payload)
                }
            }
            val request = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files/$encodedId?fields=id")
                .header("Authorization", "Bearer $accessToken")
                .patch(body)
                .build()

            executeWithRetry {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful && response.code != 404) {
                        throw mapHttpError(response.code, response.body?.string().orEmpty(), "rename")
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Streams a cloud PDF down into a temporary file, validates %PDF- header, and atomically
     * commits it into FolioIQ's private offline cache directory.
     */
    suspend fun downloadPdf(
        accessToken: String,
        driveFileId: String,
        preferredLocalName: String?,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<String> = withContext(Dispatchers.IO) {
        val tempFile = pdfStorageManager.createTempDownloadFile()
        try {
            val encodedId = URLEncoder.encode(driveFileId, Charsets.UTF_8.name())
            val request = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files/$encodedId?alt=media")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    tempFile.delete()
                    val bodyText = response.body?.string().orEmpty()
                    return@withContext Result.failure(mapHttpError(response.code, bodyText, "download"))
                }
                val body = response.body ?: run {
                    tempFile.delete()
                    return@withContext Result.failure(IllegalStateException("Empty download response."))
                }
                val totalBytes = body.contentLength()
                var bytesRead = 0L
                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            if (count == 0) continue
                            output.write(buffer, 0, count)
                            bytesRead += count
                            onProgress(bytesRead, totalBytes)
                        }
                    }
                }
            }
            pdfStorageManager.commitDownloadedPdf(tempFile, preferredLocalName)
        } catch (e: CancellationException) {
            tempFile.delete()
            throw e
        } catch (e: Exception) {
            tempFile.delete()
            Result.failure(e)
        }
    }

    /**
     * Permanently deletes the PDF file from the user's Google Drive.
     * HTTP 404 is treated as success so already-removed files do not block cleanup.
     */
    suspend fun deleteFile(accessToken: String, driveFileId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val encodedId = URLEncoder.encode(driveFileId, Charsets.UTF_8.name())
                val request = Request.Builder()
                    .url("https://www.googleapis.com/drive/v3/files/$encodedId")
                    .header("Authorization", "Bearer $accessToken")
                    .delete()
                    .build()

                executeWithRetry {
                    client.newCall(request).execute().use { response ->
                        when {
                            response.isSuccessful || response.code == 404 -> Unit
                            else -> throw mapHttpError(response.code, response.body?.string().orEmpty(), "delete")
                        }
                    }
                }
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private suspend fun ensureVaultFolder(accessToken: String): String = folderMutex.withLock {
        cachedFolderId?.takeIf { it.isNotBlank() }?.let { return@withLock it }

        val query = "mimeType='application/vnd.google-apps.folder' and trashed=false " +
            "and appProperties has { key='folioiq_vault' and value='true' }"
        val encodedQuery = URLEncoder.encode(query, Charsets.UTF_8.name())
        val searchReq = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?q=$encodedQuery&fields=files(id,name)&pageSize=1")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        val foundId = executeWithRetry {
            client.newCall(searchReq).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw mapHttpError(response.code, bodyText, "find folder")
                }
                val files = JSONObject(bodyText).optJSONArray("files")
                if (files != null && files.length() > 0) {
                    files.getJSONObject(0).optString("id").takeIf { it.isNotBlank() }
                } else null
            }
        }
        if (foundId != null) {
            cachedFolderId = foundId
            return@withLock foundId
        }

        val payload = JSONObject().apply {
            put("name", "FolioIQ")
            put("mimeType", "application/vnd.google-apps.folder")
            put("appProperties", JSONObject().put("folioiq_vault", "true"))
        }.toString()

        val createBody = object : RequestBody() {
            override fun contentType() = "application/json; charset=UTF-8".toMediaType()
            override fun writeTo(sink: BufferedSink) {
                sink.writeUtf8(payload)
            }
        }

        val createReq = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?fields=id")
            .header("Authorization", "Bearer $accessToken")
            .post(createBody)
            .build()

        val createdId = executeWithRetry {
            client.newCall(createReq).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw mapHttpError(response.code, bodyText, "create folder")
                }
                JSONObject(bodyText).optString("id").takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Could not create FolioIQ cloud folder.")
            }
        }
        cachedFolderId = createdId
        createdId
    }

    private suspend fun <T> executeWithRetry(maxAttempts: Int = 3, block: () -> T): T {
        var attempt = 0
        var backoffMs = 600L
        while (true) {
            try {
                return block()
            } catch (e: RetryableDriveException) {
                attempt++
                if (attempt >= maxAttempts) throw e.cause ?: e
                delay(backoffMs)
                backoffMs *= 2
            }
        }
    }

    private class FolderMissingException : IOException("FolioIQ cloud folder not found.")

    internal class RetryableDriveException(message: String, cause: Throwable? = null) :
        IOException(message, cause)

    companion object {
        const val RESUMABLE_THRESHOLD_BYTES = 5L * 1024L * 1024L // 5 MB

        internal fun mapHttpError(code: Int, body: String, action: String): Exception {
            val lower = body.lowercase()
            return when {
                code == 401 -> DriveAuthExpiredException()
                code == 403 && ("accessnotconfigured" in lower || "drive api has not been used" in lower) ->
                    IllegalStateException("Google Drive API is not enabled yet for this project.")
                code == 403 && "storagequotaexceeded" in lower ->
                    IllegalStateException("Your cloud storage account is full.")
                code == 403 ->
                    IllegalStateException("Cloud permission denied during $action. Reconnect Cloud Sync in Settings.")
                code == 507 ->
                    IllegalStateException("Your cloud storage account is full.")
                code == 429 ->
                    RetryableDriveException(
                        "Cloud rate limit reached. Please retry in a moment.",
                        IllegalStateException("Cloud rate limit reached. Please retry in a moment.")
                    )
                code in listOf(500, 502, 503, 504) ->
                    RetryableDriveException(
                        "Cloud service temporarily unavailable (HTTP $code). Please retry.",
                        IllegalStateException("Cloud $action failed (HTTP $code).")
                    )
                else ->
                    IllegalStateException("Cloud $action failed (HTTP $code).")
            }
        }
    }
}
