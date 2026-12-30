package com.example.data

import android.content.Context
import com.example.R
import com.example.core.ImportedPdf
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FolioRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun usersDoc(uid: String) = db.collection("users").document(uid)
    private fun foldersCol(uid: String) = usersDoc(uid).collection("folders")
    private fun docsCol(uid: String) = usersDoc(uid).collection("documents")
    private fun sharesCol(uid: String) = usersDoc(uid).collection("shares")
    private fun aiResultsCol(uid: String, docId: String) = docsCol(uid).document(docId).collection("aiResults")
    private fun chatMessagesCol(uid: String, docId: String) = docsCol(uid).document(docId).collection("chatMessages")

    // --- Observation Streams ---

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            usersDoc(userId).snapshots()
                .map { snapshot ->
                    snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error -> logFlowError(error, OperationType.GET, path, userId); throw error }
        )
    }

    fun observeFolders(userId: String): Flow<List<Folder>> = flow {
        val path = "users/$userId/folders"
        emitAll(
            foldersCol(userId).snapshots()
                .map { snapshot ->
                    snapshot.toObjects(Folder::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.name.lowercase() }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, userId); throw error }
        )
    }

    fun observeDocuments(userId: String): Flow<List<PdfDocument>> = flow {
        val path = "users/$userId/documents"
        emitAll(
            docsCol(userId).snapshots()
                .map { snapshot ->
                    snapshot.toObjects(PdfDocument::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, userId); throw error }
        )
    }

    fun observeShares(userId: String): Flow<List<DocumentShare>> = flow {
        val path = "users/$userId/shares"
        emitAll(
            sharesCol(userId).snapshots()
                .map { snapshot ->
                    snapshot.toObjects(DocumentShare::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, userId); throw error }
        )
    }

    fun observeAiResults(userId: String, docId: String): Flow<List<AiDocumentResult>> = flow {
        val path = "users/$userId/documents/$docId/aiResults"
        emitAll(
            aiResultsCol(userId, docId).snapshots()
                .map { snapshot ->
                    snapshot.toObjects(AiDocumentResult::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, userId); throw error }
        )
    }

    fun observeChatMessages(userId: String, docId: String): Flow<List<ChatMessage>> = flow {
        val path = "users/$userId/documents/$docId/chatMessages"
        emitAll(
            chatMessagesCol(userId, docId).snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, userId); throw error }
        )
    }

    private fun logFlowError(error: Throwable, op: OperationType, path: String, expectedUid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val ex = firestoreError ?: (error as? Exception)
        if (ex != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(ex, op, path)
        }
    }

    // --- Profile Mutations ---

    suspend fun ensureUserProfile(
        displayName: String,
        email: String,
        photoUrl: String?,
        defaultThemeMode: ThemeMode
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val ref = usersDoc(uid)
            path = ref.path
            val snap = ref.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName.trim().ifEmpty { "FolioIQ User" }.take(120),
                    "email" to email.trim().ifEmpty { "user@folioiq.app" }.take(200),
                    "photoUrl" to photoUrl?.take(1000)?.takeIf { it.isNotBlank() },
                    "themeMode" to defaultThemeMode.name,
                    "maxUploadMb" to 25L,
                    "storageQuotaBytes" to DEFAULT_QUOTA_BYTES,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                ref.set(payload).await()
            } else {
                val currentQuota = snap.getLong("storageQuotaBytes") ?: 0L
                if (currentQuota == 104_857_600L || currentQuota == 524_288_000L || currentQuota <= 0L) {
                    ref.update(
                        mapOf(
                            "storageQuotaBytes" to DEFAULT_QUOTA_BYTES,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfilePreferences(
        themeMode: ThemeMode? = null,
        maxUploadMb: Long? = null
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val ref = usersDoc(uid)
            path = ref.path
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            themeMode?.let { updates["themeMode"] = it.name }
            maxUploadMb?.let { updates["maxUploadMb"] = it.coerceIn(5L, 50L) }
            ref.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Folder Mutations ---

    suspend fun createFolder(name: String, parentFolderId: String?, colorHex: String?): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/folders"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(80)
            require(cleanName.isNotEmpty()) { "Folder name cannot be empty." }
            val ref = foldersCol(uid).document()
            path = ref.path
            val payload = mapOf(
                "userId" to uid,
                "name" to cleanName,
                "parentFolderId" to parentFolderId?.takeIf { it.isNotBlank() },
                "colorHex" to (colorHex ?: "#1554F9").take(16),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun renameFolder(folderId: String, newName: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/folders/$folderId"
        return try {
            val uid = requireUserId()
            val cleanName = newName.trim().take(80)
            require(folderId.isNotBlank() && cleanName.isNotEmpty()) { "Invalid folder name." }
            val ref = foldersCol(uid).document(folderId)
            path = ref.path
            ref.update(
                mapOf(
                    "name" to cleanName,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteFolderWithStrategy(
        folderId: String,
        moveDocsToTrash: Boolean,
        containedDocs: List<PdfDocument>,
        childFolders: List<Folder>
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/folders/$folderId"
        return try {
            val uid = requireUserId()
            val ref = foldersCol(uid).document(folderId)
            path = ref.path
            val ops = mutableListOf<com.google.firebase.firestore.WriteBatch.() -> Unit>()

            // Promote child folders to root safely
            childFolders.forEach { child ->
                if (child.id.isNotBlank()) {
                    val childRef = foldersCol(uid).document(child.id)
                    ops.add {
                        update(
                            childRef,
                            mapOf(
                                "parentFolderId" to FieldValue.delete(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
            }

            containedDocs.forEach { doc ->
                if (doc.id.isNotBlank()) {
                    val docRef = docsCol(uid).document(doc.id)
                    val updates = if (moveDocsToTrash) {
                        mapOf(
                            "trashed" to true,
                            "trashedAt" to FieldValue.serverTimestamp(),
                            "folderId" to FieldValue.delete(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    } else {
                        mapOf(
                            "folderId" to FieldValue.delete(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    }
                    ops.add { update(docRef, updates) }
                }
            }

            ops.add { delete(ref) }
            commitChunked(ops)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- PDF Document Mutations ---

    suspend fun createDocumentRecord(
        imported: ImportedPdf,
        folderId: String?
    ): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/documents"
        return try {
            val uid = requireUserId()
            val ref = docsCol(uid).document()
            path = ref.path
            val payload = mapOf(
                "userId" to uid,
                "filename" to imported.filename.take(180),
                "storageKey" to imported.storageKey.take(200),
                "localFilePath" to imported.localFileName.take(400),
                "fileSizeBytes" to imported.fileSizeBytes.coerceAtLeast(0L),
                "pageCount" to imported.pageCount.toLong().coerceAtLeast(0L),
                "mimeType" to "application/pdf",
                "folderId" to folderId?.takeIf { it.isNotBlank() },
                "tags" to emptyList<String>(),
                "starred" to false,
                "trashed" to false,
                "sha256Hash" to imported.sha256Hash.take(64),
                "driveSyncState" to DriveSyncState.LOCAL_ONLY.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun renameDocument(docId: String, newName: String): Result<Unit> =
        updateDocumentFields(docId, mapOf("filename" to newName.trim().take(180)))

    suspend fun moveDocumentToFolder(docId: String, folderId: String?): Result<Unit> {
        val value: Any = if (folderId.isNullOrBlank()) FieldValue.delete() else folderId
        return updateDocumentFields(docId, mapOf("folderId" to value))
    }

    suspend fun updateDocumentMetadata(
        docId: String,
        description: String?,
        tags: List<String>,
        category: String?
    ): Result<Unit> {
        val cleanTags = tags.map { it.trim().take(40) }.filter { it.isNotEmpty() }.distinct().take(15)
        val map = mutableMapOf<String, Any>(
            "tags" to cleanTags,
            "description" to (description?.trim()?.take(500)?.takeIf { it.isNotEmpty() } ?: FieldValue.delete()),
            "category" to (category?.trim()?.take(40)?.takeIf { it.isNotEmpty() } ?: FieldValue.delete())
        )
        return updateDocumentFields(docId, map)
    }

    suspend fun applySuggestedCategory(docId: String, accept: Boolean, category: String?): Result<Unit> {
        val map = if (accept && !category.isNullOrBlank()) {
            mapOf(
                "category" to category.take(40),
                "suggestedCategory" to FieldValue.delete()
            )
        } else {
            mapOf("suggestedCategory" to FieldValue.delete())
        }
        return updateDocumentFields(docId, map)
    }

    suspend fun saveSuggestedCategory(docId: String, suggestedCategory: String, tags: List<String>): Result<Unit> {
        val cleanTags = tags.map { it.trim().take(40) }.filter { it.isNotEmpty() }.distinct().take(15)
        return updateDocumentFields(
            docId,
            mapOf(
                "suggestedCategory" to suggestedCategory.take(40),
                "tags" to cleanTags
            )
        )
    }

    suspend fun toggleStarred(docId: String, starred: Boolean): Result<Unit> =
        updateDocumentFields(docId, mapOf("starred" to starred))

    suspend fun markDocumentOpened(docId: String): Result<Unit> =
        updateDocumentFields(docId, mapOf("lastOpenedAt" to FieldValue.serverTimestamp()))

    suspend fun updateDriveSyncState(
        docId: String,
        state: DriveSyncState,
        driveFileId: String? = null,
        markSyncedNow: Boolean = false
    ): Result<Unit> {
        val fields = mutableMapOf<String, Any>("driveSyncState" to state.name)
        if (!driveFileId.isNullOrBlank()) {
            fields["driveFileId"] = driveFileId.take(128)
        }
        if (markSyncedNow) {
            fields["driveSyncedAt"] = FieldValue.serverTimestamp()
        }
        return updateDocumentFields(docId, fields)
    }

    suspend fun updateLocalFilePath(docId: String, localFileName: String): Result<Unit> =
        updateDocumentFields(docId, mapOf("localFilePath" to localFileName.take(400)))

    suspend fun moveToTrash(docId: String): Result<Unit> =
        updateDocumentFields(
            docId,
            mapOf(
                "trashed" to true,
                "trashedAt" to FieldValue.serverTimestamp()
            )
        )

    suspend fun restoreFromTrash(docId: String): Result<Unit> =
        updateDocumentFields(
            docId,
            mapOf(
                "trashed" to false,
                "trashedAt" to FieldValue.delete()
            )
        )

    suspend fun permanentlyDeleteDocument(docId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/documents/$docId"
        return try {
            val uid = requireUserId()
            require(docId.isNotBlank()) { "Document ID cannot be blank." }
            val ref = docsCol(uid).document(docId)
            path = ref.path
            // Clean up child aiResults & chatMessages in chunked batches
            val ops = mutableListOf<com.google.firebase.firestore.WriteBatch.() -> Unit>()
            aiResultsCol(uid, docId).get().await().documents.forEach { docSnap ->
                ops.add { delete(docSnap.reference) }
            }
            chatMessagesCol(uid, docId).get().await().documents.forEach { docSnap ->
                ops.add { delete(docSnap.reference) }
            }
            ops.add { delete(ref) }
            commitChunked(ops)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private suspend fun updateDocumentFields(docId: String, fields: Map<String, Any>): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/documents/$docId"
        return try {
            val uid = requireUserId()
            require(docId.isNotBlank()) { "Document ID cannot be blank." }
            val ref = docsCol(uid).document(docId)
            path = ref.path
            val payload = fields.toMutableMap().apply {
                put("updatedAt", FieldValue.serverTimestamp())
            }
            ref.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- AI Results & Chat Messages ---

    suspend fun saveAiResult(
        docId: String,
        resultType: AiResultType,
        content: String,
        modelName: String
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/documents/$docId/aiResults"
        return try {
            val uid = requireUserId()
            val ref = aiResultsCol(uid, docId).document()
            path = ref.path
            val payload = mapOf(
                "userId" to uid,
                "documentId" to docId,
                "resultType" to resultType.name,
                "content" to content.trim().take(40_000),
                "modelName" to modelName.take(80),
                "createdAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveChatMessage(
        docId: String,
        role: String,
        text: String,
        pageRefs: List<String> = emptyList()
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/documents/$docId/chatMessages"
        return try {
            val uid = requireUserId()
            val ref = chatMessagesCol(uid, docId).document()
            path = ref.path
            val cleanRefs = pageRefs.map { it.trim().take(20) }.filter { it.isNotEmpty() }.distinct().take(20)
            val payload = mapOf(
                "userId" to uid,
                "documentId" to docId,
                "role" to if (role == "MODEL") "MODEL" else "USER",
                "text" to text.trim().take(20_000),
                "pageRefs" to cleanRefs,
                "createdAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun clearChatHistory(docId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/documents/$docId/chatMessages"
        return try {
            val uid = requireUserId()
            val snap = chatMessagesCol(uid, docId).get().await()
            val ops = snap.documents.map<DocumentSnapshot, com.google.firebase.firestore.WriteBatch.() -> Unit> { docSnap ->
                { delete(docSnap.reference) }
            }
            commitChunked(ops)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Document Shares ---

    suspend fun createShare(
        doc: PdfDocument,
        recipientEmail: String?,
        permission: SharePermission,
        tokenHash: String,
        expiresAt: Timestamp?
    ): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/shares"
        return try {
            val uid = requireUserId()
            val ref = sharesCol(uid).document()
            path = ref.path
            val payload = mapOf(
                "userId" to uid,
                "documentId" to doc.id,
                "documentFilename" to doc.filename.take(180),
                "recipientEmail" to recipientEmail?.trim()?.take(200)?.takeIf { it.isNotEmpty() },
                "permission" to permission.name,
                "tokenHash" to tokenHash.take(128),
                "revoked" to false,
                "expiresAt" to expiresAt,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun revokeShare(shareId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/shares/$shareId"
        return try {
            val uid = requireUserId()
            val ref = sharesCol(uid).document(shareId)
            path = ref.path
            ref.update(
                mapOf(
                    "revoked" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteShare(shareId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/shares/$shareId"
        return try {
            val uid = requireUserId()
            val ref = sharesCol(uid).document(shareId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private suspend fun commitChunked(ops: List<com.google.firebase.firestore.WriteBatch.() -> Unit>) {
        if (ops.isEmpty()) return
        ops.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { op -> batch.op() }
            batch.commit().await()
        }
    }
}
