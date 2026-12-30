package com.example.data

import com.example.core.PdfStorageManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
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
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

class DriveAuthExpiredException : IOException("Cloud access token expired.")

class GoogleDriveSyncRepository(
    private val pdfStorageManager: PdfStorageManager
) {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    private val folderMutex = Mutex()

    @Volatile
    private var cachedFolderId: String? = null

    fun clearSession() {
        cachedFolderId = null
    }

    /**
     * Streams a local PDF directly to the user's dedicated FolioIQ folder in Google Drive
     * using multipart/related upload so large PDFs are never loaded entirely into memory.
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
            val folderId = ensureVaultFolder(accessToken)
            val boundary = "folioiq_${UUID.randomUUID().toString().replace("-", "")}"
            val metadataJson = JSONObject().apply {
                put("name", filename)
                put("mimeType", "application/pdf")
                put("parents", org.json.JSONArray().put(folderId))
                if (!sha256Hash.isNullOrBlank()) {
                    put("appProperties", JSONObject().put("folioiq_sha256", sha256Hash))
                }
            }.toString()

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

            client.newCall(request).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(mapHttpError(response.code, bodyText, "upload"))
                }
                val fileId = JSONObject(bodyText).optString("id")
                if (fileId.isBlank()) {
                    Result.failure(IllegalStateException("Cloud upload returned no file ID."))
                } else {
                    Result.success(fileId)
                }
            }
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

                client.newCall(request).execute().use { response ->
                    when {
                        response.isSuccessful || response.code == 404 -> Result.success(Unit)
                        else -> Result.failure(
                            mapHttpError(response.code, response.body?.string().orEmpty(), "delete")
                        )
                    }
                }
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

        client.newCall(searchReq).execute().use { response ->
            val bodyText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw mapHttpError(response.code, bodyText, "find folder")
            }
            val files = JSONObject(bodyText).optJSONArray("files")
            if (files != null && files.length() > 0) {
                val existingId = files.getJSONObject(0).optString("id")
                if (existingId.isNotBlank()) {
                    cachedFolderId = existingId
                    return@withLock existingId
                }
            }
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

        client.newCall(createReq).execute().use { response ->
            val bodyText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw mapHttpError(response.code, bodyText, "create folder")
            }
            val newId = JSONObject(bodyText).optString("id")
            if (newId.isBlank()) {
                throw IllegalStateException("Could not create FolioIQ cloud folder.")
            }
            cachedFolderId = newId
            newId
        }
    }

    private fun mapHttpError(code: Int, body: String, action: String): Exception {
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
                IllegalStateException("Cloud rate limit reached. Please retry in a moment.")
            else ->
                IllegalStateException("Cloud $action failed (HTTP $code).")
        }
    }
}
