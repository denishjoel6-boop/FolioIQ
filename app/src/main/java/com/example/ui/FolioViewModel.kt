package com.example.ui

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.DriveAuthResult
import com.example.core.FormatUtils
import com.example.core.GoogleDriveAuthManager
import com.example.core.PdfStorageManager
import com.example.core.friendlyFirestoreMessage
import com.example.data.AiDocumentRepository
import com.example.data.AiDocumentResult
import com.example.data.AiResultType
import com.example.data.AppDestination
import com.example.data.CategorySuggestion
import com.example.data.ChatMessage
import com.example.data.DocumentShare
import com.example.data.DriveAuthExpiredException
import com.example.data.DriveSyncState
import com.example.data.FolioRepository
import com.example.data.GoogleDriveSyncRepository
import com.example.data.Folder
import com.example.data.LiveStorageQuota
import com.example.data.PdfDocument
import com.example.data.SortField
import com.example.data.ThemeMode
import com.example.data.ThemePreferences
import com.example.data.UiState
import com.example.data.UserProfile
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.ArrayDeque

sealed interface AiStreamState {
    data object Idle : AiStreamState
    data object Loading : AiStreamState
    data class Streaming(val text: String, val label: String) : AiStreamState
    data class Success(val text: String, val modelName: String) : AiStreamState
    data class Error(val message: String) : AiStreamState
}

data class UploadProgress(
    val active: Boolean = false,
    val currentFile: String = "",
    val completedCount: Int = 0,
    val totalCount: Int = 0
)

data class SnackbarMessage(
    val text: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null
)

enum class CloudConnectionState {
    UNKNOWN, CONNECTED, DISCONNECTED
}

data class CloudDownloadProgress(
    val active: Boolean = false,
    val docId: String? = null,
    val filename: String = "",
    val bytesRead: Long = 0L,
    val totalBytes: Long = -1L
)

private const val TAG = "FolioViewModel"
private const val STOP_TIMEOUT_MS = 5_000L

@OptIn(ExperimentalCoroutinesApi::class)
class FolioViewModel(
    private val repository: FolioRepository,
    private val aiRepository: AiDocumentRepository,
    val pdfStorageManager: PdfStorageManager,
    private val driveAuthManager: GoogleDriveAuthManager,
    private val driveSyncRepository: GoogleDriveSyncRepository,
    private val themePreferences: ThemePreferences,
    val currentUserId: String,
    userDisplayName: String,
    userEmail: String,
    userPhotoUrl: String?
) : ViewModel() {

    private val _destination = MutableStateFlow(AppDestination.DASHBOARD)
    val destination: StateFlow<AppDestination> = _destination.asStateFlow()

    private val _activeFolderId = MutableStateFlow<String?>(null)
    val activeFolderId: StateFlow<String?> = _activeFolderId.asStateFlow()

    private val _viewerDocId = MutableStateFlow<String?>(null)
    val viewerDocId: StateFlow<String?> = _viewerDocId.asStateFlow()

    private val _aiDocId = MutableStateFlow<String?>(null)
    val aiDocId: StateFlow<String?> = _aiDocId.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow<String?>(null)
    val selectedCategory: StateFlow<String?> = _selectedCategory.asStateFlow()

    private val _sortField = MutableStateFlow(SortField.UPDATED_DESC)
    val sortField: StateFlow<SortField> = _sortField.asStateFlow()

    private val _isGridView = MutableStateFlow(false)
    val isGridView: StateFlow<Boolean> = _isGridView.asStateFlow()

    private val _duplicatesOnly = MutableStateFlow(false)
    val duplicatesOnly: StateFlow<Boolean> = _duplicatesOnly.asStateFlow()

    private val _uploadProgress = MutableStateFlow(UploadProgress())
    val uploadProgress: StateFlow<UploadProgress> = _uploadProgress.asStateFlow()

    private val _summaryState = MutableStateFlow<AiStreamState>(AiStreamState.Idle)
    val summaryState: StateFlow<AiStreamState> = _summaryState.asStateFlow()

    private val _chatStreamState = MutableStateFlow<AiStreamState>(AiStreamState.Idle)
    val chatStreamState: StateFlow<AiStreamState> = _chatStreamState.asStateFlow()

    private val _categoryState = MutableStateFlow<UiState<CategorySuggestion?>>(UiState.Success(null))
    val categoryState: StateFlow<UiState<CategorySuggestion?>> = _categoryState.asStateFlow()

    private val _failedChatQuestion = MutableStateFlow<String?>(null)
    val failedChatQuestion: StateFlow<String?> = _failedChatQuestion.asStateFlow()

    private val _cachedLocalFiles = MutableStateFlow<Set<String>>(emptySet())
    val cachedLocalFiles: StateFlow<Set<String>> = _cachedLocalFiles.asStateFlow()

    private val _liveStorageQuota = MutableStateFlow(LiveStorageQuota())
    val liveStorageQuota: StateFlow<LiveStorageQuota> = _liveStorageQuota.asStateFlow()

    private val _snackbars = MutableSharedFlow<SnackbarMessage>(extraBufferCapacity = 8)
    val snackbars: SharedFlow<SnackbarMessage> = _snackbars.asSharedFlow()

    private val _cloudConnectionState = MutableStateFlow(CloudConnectionState.UNKNOWN)
    val cloudConnectionState: StateFlow<CloudConnectionState> = _cloudConnectionState.asStateFlow()

    private val _cloudDownloadProgress = MutableStateFlow(CloudDownloadProgress())
    val cloudDownloadProgress: StateFlow<CloudDownloadProgress> = _cloudDownloadProgress.asStateFlow()

    private val _isBulkSyncing = MutableStateFlow(false)
    val isBulkSyncing: StateFlow<Boolean> = _isBulkSyncing.asStateFlow()

    private val _pendingDriveResolution = MutableSharedFlow<PendingIntent>(extraBufferCapacity = 4)
    val pendingDriveResolution: SharedFlow<PendingIntent> = _pendingDriveResolution.asSharedFlow()

    private val deletingDocIds = mutableSetOf<String>()
    private val syncingDocIds = mutableSetOf<String>()
    private val pendingUploadBatches = ArrayDeque<Pair<List<Uri>, String?>>()
    private var pendingDriveAction: (() -> Unit)? = null
    private var downloadJob: Job? = null
    private var quotaJob: Job? = null

    private fun emitSnackbar(text: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
        _snackbars.tryEmit(SnackbarMessage(text = text, actionLabel = actionLabel, onAction = onAction))
    }

    private var uploadJob: Job? = null
    private var summaryJob: Job? = null
    private var chatJob: Job? = null
    private var categorizeJob: Job? = null

    val profileState: StateFlow<UiState<UserProfile?>> =
        repository.observeProfile(currentUserId)
            .toUiState("Failed to load profile")

    val foldersState: StateFlow<UiState<List<Folder>>> =
        repository.observeFolders(currentUserId)
            .toUiState("Failed to load folders")

    val documentsState: StateFlow<UiState<List<PdfDocument>>> =
        repository.observeDocuments(currentUserId)
            .toUiState("Failed to load documents")

    val sharesState: StateFlow<UiState<List<DocumentShare>>> =
        repository.observeShares(currentUserId)
            .toUiState("Failed to load shares")

    val activeAiResults: StateFlow<UiState<List<AiDocumentResult>>> =
        _aiDocId.flatMapLatest { docId ->
            if (docId.isNullOrBlank()) flowOf(emptyList())
            else repository.observeAiResults(currentUserId, docId)
        }.toUiState("Failed to load saved AI results")

    val activeChatMessages: StateFlow<UiState<List<ChatMessage>>> =
        _aiDocId.flatMapLatest { docId ->
            if (docId.isNullOrBlank()) flowOf(emptyList())
            else repository.observeChatMessages(currentUserId, docId)
        }.toUiState("Failed to load chat history")

    init {
        refreshCachedLocalFiles()
        viewModelScope.launch {
            repository.ensureUserProfile(
                displayName = userDisplayName,
                email = userEmail,
                photoUrl = userPhotoUrl,
                defaultThemeMode = ThemeMode.SYSTEM
            )
        }
        viewModelScope.launch {
            val cached = driveAuthManager.getCachedToken()
            if (!cached.isNullOrBlank()) {
                _cloudConnectionState.value = CloudConnectionState.CONNECTED
                refreshStorageQuota(cached)
            }
        }
    }

    fun refreshCachedLocalFiles() {
        viewModelScope.launch {
            _cachedLocalFiles.value = pdfStorageManager.listCachedFileNames()
        }
    }

    private fun refreshStorageQuota(accessToken: String?) {
        val token = accessToken?.takeIf { it.isNotBlank() } ?: return
        quotaJob?.cancel()
        quotaJob = viewModelScope.launch {
            driveSyncRepository.fetchStorageQuota(token).onSuccess { quota ->
                _liveStorageQuota.value = quota
            }.onFailure { err ->
                if (err is DriveAuthExpiredException) {
                    driveAuthManager.clearToken()
                    _cloudConnectionState.value = CloudConnectionState.DISCONNECTED
                }
            }
        }
    }

    private fun <T> Flow<T>.toUiState(fallbackError: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, fallbackError, rootError)
                emit(UiState.Error(friendlyFirestoreMessage(rootError, fallbackError)))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    // --- Navigation ---

    fun navigateTo(dest: AppDestination) {
        _destination.value = dest
        _viewerDocId.value = null
        _aiDocId.value = null
    }

    fun openFolder(folderId: String?) {
        _activeFolderId.value = folderId
        _destination.value = AppDestination.FOLDERS
    }

    fun ensureLocalAndRun(doc: PdfDocument, missingMessage: String, onReady: suspend () -> Unit) {
        val localName = doc.localFilePath
        if (!localName.isNullOrBlank() &&
            (localName in _cachedLocalFiles.value || pdfStorageManager.fileExists(localName))
        ) {
            if (localName !in _cachedLocalFiles.value) refreshCachedLocalFiles()
            viewModelScope.launch { onReady() }
        } else if (!doc.driveFileId.isNullOrBlank()) {
            downloadFromCloudAndRun(doc, onReady)
        } else {
            emitSnackbar(missingMessage)
        }
    }

    fun prepareDirectShare(doc: PdfDocument, onShareReady: (PdfDocument) -> Unit) {
        ensureLocalAndRun(
            doc = doc,
            missingMessage = "This PDF is not cached on this device or synced to cloud yet."
        ) {
            onShareReady(doc)
        }
    }

    fun prepareExport(doc: PdfDocument, onExportReady: (PdfDocument) -> Unit) {
        ensureLocalAndRun(
            doc = doc,
            missingMessage = "This PDF is not available on this device or cloud yet."
        ) {
            onExportReady(doc)
        }
    }

    fun openPdfViewer(doc: PdfDocument) {
        ensureLocalAndRun(
            doc = doc,
            missingMessage = "This PDF is not cached on this device or synced to cloud yet."
        ) {
            _viewerDocId.value = doc.id
            _aiDocId.value = null
            repository.markDocumentOpened(doc.id)
        }
    }

    fun closePdfViewer() {
        _viewerDocId.value = null
    }

    fun openAiAssistant(doc: PdfDocument) {
        ensureLocalAndRun(
            doc = doc,
            missingMessage = "Download or upload this PDF before using AI Assistant."
        ) {
            if (_aiDocId.value != doc.id) {
                summaryJob?.cancel()
                chatJob?.cancel()
                categorizeJob?.cancel()
                _summaryState.value = AiStreamState.Idle
                _chatStreamState.value = AiStreamState.Idle
                _failedChatQuestion.value = null
                _categoryState.value = UiState.Success(null)
            }
            _aiDocId.value = doc.id
        }
    }

    fun closeAiAssistant() {
        _aiDocId.value = null
    }

    // --- Search / Filter / View ---

    fun setSearchQuery(q: String) { _searchQuery.value = q }
    fun setSelectedCategory(cat: String?) { _selectedCategory.value = cat }
    fun setSortField(sort: SortField) { _sortField.value = sort }
    fun toggleGridView() { _isGridView.value = !_isGridView.value }
    fun toggleDuplicatesOnly() { _duplicatesOnly.value = !_duplicatesOnly.value }

    // --- Upload PDFs ---

    fun uploadPdfs(uris: List<Uri>, targetFolderId: String? = null) {
        if (uris.isEmpty()) return
        pendingUploadBatches.addLast(uris to targetFolderId)
        if (uploadJob?.isActive == true) {
            emitSnackbar("Queued ${FormatUtils.pluralize(uris.size, "PDF")} for upload")
            return
        }
        uploadJob = viewModelScope.launch {
            var totalSuccess = 0
            var totalDuplicates = 0
            val errors = mutableListOf<String>()

            while (pendingUploadBatches.isNotEmpty()) {
                val (batchUris, folderId) = pendingUploadBatches.removeFirst()
                val maxMb = (profileState.value as? UiState.Success)?.data?.maxUploadMb ?: 25L
                val maxBytes = maxMb * 1024L * 1024L
                val existingHashes = (documentsState.value as? UiState.Success)?.data
                    ?.filter { !it.trashed && !it.sha256Hash.isNullOrBlank() }
                    ?.mapNotNull { it.sha256Hash }
                    ?.toMutableSet()
                    ?: mutableSetOf()

                batchUris.forEachIndexed { idx, uri ->
                    _uploadProgress.value = UploadProgress(
                        active = true,
                        currentFile = "Validating PDF ${idx + 1} of ${batchUris.size}...",
                        completedCount = idx,
                        totalCount = batchUris.size
                    )
                    val importedResult = pdfStorageManager.importPdf(uri, maxBytes)
                    importedResult.fold(
                        onSuccess = { imported ->
                            if (!existingHashes.add(imported.sha256Hash)) totalDuplicates++
                            _uploadProgress.value = UploadProgress(
                                active = true,
                                currentFile = "Saving ${imported.filename}...",
                                completedCount = idx,
                                totalCount = batchUris.size
                            )
                            val recordResult = repository.createDocumentRecord(imported, folderId)
                            recordResult.fold(
                                onSuccess = { docId ->
                                    totalSuccess++
                                    _cachedLocalFiles.value = _cachedLocalFiles.value + imported.localFileName
                                    if (_cloudConnectionState.value == CloudConnectionState.CONNECTED ||
                                        driveAuthManager.getCachedToken() != null
                                    ) {
                                        syncNewUploadSilently(
                                            docId = docId,
                                            localFileName = imported.localFileName,
                                            filename = imported.filename,
                                            sha256Hash = imported.sha256Hash
                                        )
                                    }
                                },
                                onFailure = { err ->
                                    pdfStorageManager.deleteLocalFile(imported.localFileName)
                                    errors.add(err.localizedMessage ?: "Failed to save ${imported.filename}")
                                }
                            )
                        },
                        onFailure = { err ->
                            errors.add(err.localizedMessage ?: "Invalid PDF file")
                        }
                    )
                }
            }

            _uploadProgress.value = UploadProgress(active = false)
            refreshCachedLocalFiles()
            when {
                totalSuccess > 0 && totalDuplicates > 0 && errors.isEmpty() ->
                    emitSnackbar("Uploaded ${FormatUtils.pluralize(totalSuccess, "PDF")} · ${FormatUtils.pluralize(totalDuplicates, "duplicate")} detected")
                totalSuccess > 0 && errors.isEmpty() ->
                    emitSnackbar("Uploaded ${FormatUtils.pluralize(totalSuccess, "PDF")} successfully")
                totalSuccess > 0 ->
                    emitSnackbar("Uploaded ${FormatUtils.pluralize(totalSuccess, "PDF")}; ${errors.size} failed: ${errors.first()}")
                errors.isNotEmpty() ->
                    emitSnackbar(errors.first())
            }
        }
    }

    fun cancelUpload() {
        pendingUploadBatches.clear()
        uploadJob?.cancel()
        uploadJob = null
        _uploadProgress.value = UploadProgress(active = false)
        refreshCachedLocalFiles()
        emitSnackbar("Upload cancelled")
    }

    // --- Folder Actions ---

    fun createFolder(name: String, parentFolderId: String?, colorHex: String?) {
        viewModelScope.launch {
            repository.createFolder(name, parentFolderId, colorHex).fold(
                onSuccess = { emitSnackbar("Folder created") },
                onFailure = { emitSnackbar(friendlyFirestoreMessage(it, "Could not create folder")) }
            )
        }
    }

    fun renameFolder(folderId: String, newName: String) {
        viewModelScope.launch {
            repository.renameFolder(folderId, newName).fold(
                onSuccess = { emitSnackbar("Folder renamed") },
                onFailure = { emitSnackbar(friendlyFirestoreMessage(it, "Could not rename folder")) }
            )
        }
    }

    fun deleteFolder(folder: Folder, moveDocsToTrash: Boolean) {
        val allDocs = (documentsState.value as? UiState.Success)?.data.orEmpty()
        val allFolders = (foldersState.value as? UiState.Success)?.data.orEmpty()
        val containedDocs = allDocs.filter { it.folderId == folder.id }
        val childFolders = allFolders.filter { it.parentFolderId == folder.id }
        viewModelScope.launch {
            repository.deleteFolderWithStrategy(folder.id, moveDocsToTrash, containedDocs, childFolders).fold(
                onSuccess = {
                    if (_activeFolderId.value == folder.id) _activeFolderId.value = folder.parentFolderId
                    val action = if (moveDocsToTrash) "moved to Trash" else "moved to root"
                    emitSnackbar("Folder deleted · ${FormatUtils.pluralize(containedDocs.size, "file")} $action")
                },
                onFailure = { emitSnackbar(friendlyFirestoreMessage(it, "Could not delete folder")) }
            )
        }
    }

    // --- Document Actions ---

    fun renameDocument(doc: PdfDocument, newName: String) {
        val safeName = FormatUtils.sanitizePdfFilename(newName)
        viewModelScope.launch {
            repository.renameDocument(doc.id, safeName).fold(
                onSuccess = {
                    val driveId = doc.driveFileId
                    if (!driveId.isNullOrBlank()) {
                        val token = tryObtainDriveTokenSilent()
                        if (token != null) {
                            driveSyncRepository.renameFile(token, driveId, safeName).onFailure { err ->
                                if (err is DriveAuthExpiredException) driveAuthManager.clearToken()
                            }
                        }
                    }
                    emitSnackbar("Renamed to $safeName")
                },
                onFailure = { emitSnackbar(friendlyFirestoreMessage(it, "Could not rename file")) }
            )
        }
    }

    fun moveDocument(doc: PdfDocument, targetFolderId: String?) {
        viewModelScope.launch {
            repository.moveDocumentToFolder(doc.id, targetFolderId).fold(
                onSuccess = { emitSnackbar("Document moved") },
                onFailure = { emitSnackbar(friendlyFirestoreMessage(it, "Could not move document")) }
            )
        }
    }

    fun updateDocumentMetadata(doc: PdfDocument, description: String?, tags: List<String>, category: String?) {
        viewModelScope.launch {
            repository.updateDocumentMetadata(doc.id, description, tags, category).fold(
                onSuccess = { emitSnackbar("Details updated") },
                onFailure = { emitSnackbar(friendlyFirestoreMessage(it, "Could not save details")) }
            )
        }
    }

    fun toggleStar(doc: PdfDocument) {
        viewModelScope.launch {
            repository.toggleStarred(doc.id, !doc.starred).fold(
                onSuccess = {
                    emitSnackbar(if (!doc.starred) "Added to Starred" else "Removed from Starred")
                },
                onFailure = { emitSnackbar(friendlyFirestoreMessage(it, "Could not update favorite")) }
            )
        }
    }

    fun moveToTrash(doc: PdfDocument) {
        viewModelScope.launch {
            repository.moveToTrash(doc.id).fold(
                onSuccess = {
                    if (_viewerDocId.value == doc.id) _viewerDocId.value = null
                    emitSnackbar(
                        text = "Moved '${doc.filename}' to Trash",
                        actionLabel = "Undo",
                        onAction = { restoreFromTrash(doc) }
                    )
                },
                onFailure = { emitSnackbar(friendlyFirestoreMessage(it, "Could not move to Trash")) }
            )
        }
    }

    fun restoreFromTrash(doc: PdfDocument) {
        viewModelScope.launch {
            repository.restoreFromTrash(doc.id).fold(
                onSuccess = { emitSnackbar("Restored '${doc.filename}'") },
                onFailure = { emitSnackbar(friendlyFirestoreMessage(it, "Could not restore document")) }
            )
        }
    }

    fun permanentlyDelete(doc: PdfDocument) {
        if (!deletingDocIds.add(doc.id)) return
        val capturedDriveId = doc.driveFileId
        val capturedLocalPath = doc.localFilePath
        viewModelScope.launch {
            try {
                // Delete Firestore record first so a Firestore failure never orphans/loses the cloud copy.
                repository.permanentlyDeleteDocument(doc.id).fold(
                    onSuccess = {
                        pdfStorageManager.deleteLocalFile(capturedLocalPath)
                        refreshCachedLocalFiles()
                        if (_viewerDocId.value == doc.id) _viewerDocId.value = null
                        if (_aiDocId.value == doc.id) _aiDocId.value = null

                        var cloudDeleted = true
                        if (!capturedDriveId.isNullOrBlank()) {
                            val token = tryObtainDriveTokenSilent()
                            if (token != null) {
                                val res = driveSyncRepository.deleteFile(token, capturedDriveId)
                                if (res.exceptionOrNull() is DriveAuthExpiredException) {
                                    driveAuthManager.clearToken()
                                    _cloudConnectionState.value = CloudConnectionState.DISCONNECTED
                                    cloudDeleted = false
                                } else {
                                    cloudDeleted = res.isSuccess
                                    if (cloudDeleted) refreshStorageQuota(token)
                                }
                            } else {
                                cloudDeleted = false
                            }
                        }
                        val suffix = if (!capturedDriveId.isNullOrBlank() && !cloudDeleted) {
                            " (cloud copy could not be removed while disconnected)"
                        } else ""
                        emitSnackbar(
                            "Permanently deleted '${doc.filename}' · Freed ${FormatUtils.formatFileSize(doc.fileSizeBytes)}$suffix"
                        )
                    },
                    onFailure = { emitSnackbar(friendlyFirestoreMessage(it, "Could not delete document")) }
                )
            } finally {
                deletingDocIds.remove(doc.id)
            }
        }
    }

    fun emptyTrash() {
        val trashed = (documentsState.value as? UiState.Success)?.data?.filter { it.trashed }.orEmpty()
        if (trashed.isEmpty()) return
        viewModelScope.launch {
            var token = tryObtainDriveTokenSilent()
            var count = 0
            var cloudOrphanCount = 0
            var freedBytes = 0L
            trashed.forEach { doc ->
                if (deletingDocIds.add(doc.id)) {
                    try {
                        val capturedDriveId = doc.driveFileId
                        if (repository.permanentlyDeleteDocument(doc.id).isSuccess) {
                            pdfStorageManager.deleteLocalFile(doc.localFilePath)
                            if (_viewerDocId.value == doc.id) _viewerDocId.value = null
                            if (_aiDocId.value == doc.id) _aiDocId.value = null
                            count++
                            freedBytes += doc.fileSizeBytes.coerceAtLeast(0L)
                            if (!capturedDriveId.isNullOrBlank()) {
                                val activeToken = token
                                if (activeToken != null) {
                                    val res = driveSyncRepository.deleteFile(activeToken, capturedDriveId)
                                    if (res.exceptionOrNull() is DriveAuthExpiredException) {
                                        driveAuthManager.clearToken()
                                        _cloudConnectionState.value = CloudConnectionState.DISCONNECTED
                                        token = null
                                        cloudOrphanCount++
                                    } else if (res.isFailure) {
                                        cloudOrphanCount++
                                    }
                                } else {
                                    cloudOrphanCount++
                                }
                            }
                        }
                    } finally {
                        deletingDocIds.remove(doc.id)
                    }
                }
            }
            refreshCachedLocalFiles()
            token?.let { refreshStorageQuota(it) }
            if (count > 0) {
                val warn = if (cloudOrphanCount > 0) {
                    " · ${FormatUtils.pluralize(cloudOrphanCount, "cloud copy", "cloud copies")} couldn't be removed while disconnected"
                } else ""
                emitSnackbar(
                    "Permanently deleted ${FormatUtils.pluralize(count, "file")} · Freed ${FormatUtils.formatFileSize(freedBytes)}$warn"
                )
            } else {
                emitSnackbar("Could not empty Trash. Please try again.")
            }
        }
    }

    fun exportPdf(doc: PdfDocument, destinationUri: Uri) {
        viewModelScope.launch {
            pdfStorageManager.exportPdfToUri(doc.localFilePath, destinationUri).fold(
                onSuccess = { emitSnackbar("Exported '${doc.filename}'") },
                onFailure = { emitSnackbar(it.localizedMessage ?: "Export failed") }
            )
        }
    }

    // --- Legacy Share Management ---

    fun revokeShare(share: DocumentShare) {
        viewModelScope.launch {
            repository.revokeShare(share.id).fold(
                onSuccess = { emitSnackbar("Share access revoked") },
                onFailure = { emitSnackbar(friendlyFirestoreMessage(it, "Could not revoke link")) }
            )
        }
    }

    fun deleteShare(share: DocumentShare) {
        viewModelScope.launch {
            repository.deleteShare(share.id).fold(
                onSuccess = { emitSnackbar("Share record removed") },
                onFailure = { emitSnackbar(friendlyFirestoreMessage(it, "Could not remove share")) }
            )
        }
    }

    // --- AI Document Intelligence ---

    fun generateSummary(doc: PdfDocument, detailed: Boolean) {
        summaryJob?.cancel()
        summaryJob = viewModelScope.launch {
            _summaryState.value = AiStreamState.Loading
            val result = aiRepository.streamSummary(doc, detailed) { partial ->
                if (_aiDocId.value == doc.id) {
                    _summaryState.value = AiStreamState.Streaming(
                        text = partial,
                        label = if (detailed) "Detailed analysis" else "Executive summary"
                    )
                }
            }
            result.fold(
                onSuccess = { (summaryText, modelName) ->
                    if (_aiDocId.value == doc.id) {
                        _summaryState.value = AiStreamState.Success(summaryText, modelName)
                    }
                    repository.saveAiResult(
                        docId = doc.id,
                        resultType = if (detailed) AiResultType.SUMMARY_DETAILED else AiResultType.SUMMARY_SHORT,
                        content = summaryText,
                        modelName = modelName
                    )
                },
                onFailure = { err ->
                    if (_aiDocId.value == doc.id) {
                        _summaryState.value = AiStreamState.Error(
                            err.localizedMessage ?: "Failed to summarize this PDF."
                        )
                    }
                }
            )
        }
    }

    fun sendChatQuestion(doc: PdfDocument, question: String, saveUserMessage: Boolean = true) {
        val clean = question.trim()
        if (clean.isEmpty()) return
        chatJob?.cancel()
        val prior = (activeChatMessages.value as? UiState.Success)?.data.orEmpty()
        chatJob = viewModelScope.launch {
            _chatStreamState.value = AiStreamState.Loading
            _failedChatQuestion.value = null
            if (saveUserMessage) {
                repository.saveChatMessage(doc.id, "USER", clean).onFailure { err ->
                    Log.w(TAG, "Failed to persist user chat message", err)
                }
            }
            val answerResult = aiRepository.streamChatAnswer(doc, prior, clean) { partial ->
                if (_aiDocId.value == doc.id) {
                    _chatStreamState.value = AiStreamState.Streaming(partial, "Answering from PDF...")
                }
            }
            answerResult.fold(
                onSuccess = { answer ->
                    if (_aiDocId.value == doc.id) {
                        _chatStreamState.value = AiStreamState.Idle
                        _failedChatQuestion.value = null
                    }
                    repository.saveChatMessage(doc.id, "MODEL", answer.text, answer.pageRefs)
                },
                onFailure = { err ->
                    if (_aiDocId.value == doc.id) {
                        _failedChatQuestion.value = clean
                        _chatStreamState.value = AiStreamState.Error(
                            err.localizedMessage ?: "Could not answer question."
                        )
                    }
                }
            )
        }
    }

    fun retryLastChatQuestion(doc: PdfDocument) {
        val lastFailed = _failedChatQuestion.value ?: return
        sendChatQuestion(doc, lastFailed, saveUserMessage = false)
    }

    fun clearChat(doc: PdfDocument) {
        chatJob?.cancel()
        _chatStreamState.value = AiStreamState.Idle
        _failedChatQuestion.value = null
        viewModelScope.launch {
            repository.clearChatHistory(doc.id).fold(
                onSuccess = { emitSnackbar("Conversation cleared") },
                onFailure = { emitSnackbar(friendlyFirestoreMessage(it, "Could not clear chat")) }
            )
        }
    }

    fun runCategorization(doc: PdfDocument) {
        categorizeJob?.cancel()
        categorizeJob = viewModelScope.launch {
            _categoryState.value = UiState.Loading
            aiRepository.suggestCategory(doc).fold(
                onSuccess = { suggestion ->
                    if (_aiDocId.value == doc.id) {
                        _categoryState.value = UiState.Success(suggestion)
                    }
                    repository.saveAiResult(
                        docId = doc.id,
                        resultType = AiResultType.CATEGORY,
                        content = "${suggestion.category} (${suggestion.confidence}): ${suggestion.rationale}",
                        modelName = suggestion.modelName
                    )
                },
                onFailure = { err ->
                    if (_aiDocId.value == doc.id) {
                        _categoryState.value = UiState.Error(
                            err.localizedMessage ?: "Could not categorize document."
                        )
                    }
                }
            )
        }
    }

    fun acceptSuggestedCategory(doc: PdfDocument, suggestion: CategorySuggestion) {
        viewModelScope.launch {
            val mergedTags = (doc.tags + suggestion.suggestedTags).distinct().take(15)
            repository.updateDocumentMetadata(doc.id, doc.description, mergedTags, suggestion.category).fold(
                onSuccess = {
                    _categoryState.value = UiState.Success(null)
                    emitSnackbar("Applied '${suggestion.category}' and ${suggestion.suggestedTags.size} tags")
                },
                onFailure = { emitSnackbar(friendlyFirestoreMessage(it, "Could not apply category")) }
            )
        }
    }

    fun dismissSuggestedCategory() {
        _categoryState.value = UiState.Success(null)
    }

    // --- Settings ---

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            themePreferences.setThemeMode(mode)
            repository.updateProfilePreferences(themeMode = mode)
        }
    }

    fun setMaxUploadMb(mb: Long) {
        viewModelScope.launch {
            repository.updateProfilePreferences(maxUploadMb = mb).fold(
                onSuccess = { emitSnackbar("Max upload size set to $mb MB") },
                onFailure = { emitSnackbar(friendlyFirestoreMessage(it, "Could not save setting")) }
            )
        }
    }

    // --- Cloud Sync ---

    fun connectCloudSync() {
        viewModelScope.launch {
            when (val res = driveAuthManager.authorize()) {
                is DriveAuthResult.Authorized -> {
                    _cloudConnectionState.value = CloudConnectionState.CONNECTED
                    refreshStorageQuota(res.accessToken)
                    emitSnackbar("Cloud sync connected")
                    syncAllPendingToCloud()
                }
                is DriveAuthResult.ResolutionRequired -> {
                    pendingDriveAction = {
                        _cloudConnectionState.value = CloudConnectionState.CONNECTED
                        refreshStorageQuota(driveAuthManager.getCachedToken())
                        emitSnackbar("Cloud sync connected")
                        syncAllPendingToCloud()
                    }
                    _pendingDriveResolution.tryEmit(res.pendingIntent)
                }
                is DriveAuthResult.Error -> {
                    _cloudConnectionState.value = CloudConnectionState.DISCONNECTED
                    emitSnackbar(res.message)
                }
            }
        }
    }

    fun onDriveResolutionResult(intent: Intent?) {
        when (val res = driveAuthManager.handleResolutionIntent(intent)) {
            is DriveAuthResult.Authorized -> {
                _cloudConnectionState.value = CloudConnectionState.CONNECTED
                refreshStorageQuota(res.accessToken)
                val action = pendingDriveAction
                pendingDriveAction = null
                action?.invoke()
            }
            is DriveAuthResult.Error -> {
                pendingDriveAction = null
                _cloudConnectionState.value = CloudConnectionState.DISCONNECTED
                emitSnackbar(res.message)
            }
            is DriveAuthResult.ResolutionRequired -> Unit
        }
    }

    fun syncDocumentToCloud(doc: PdfDocument) {
        if (!syncingDocIds.add(doc.id)) return
        val localFile = pdfStorageManager.getFile(doc.localFilePath)
        if (localFile == null) {
            syncingDocIds.remove(doc.id)
            emitSnackbar("Local copy not found for '${doc.filename}'.")
            return
        }
        viewModelScope.launch {
            try {
                val token = obtainDriveTokenInteractive { syncDocumentToCloud(doc) } ?: return@launch
                repository.updateDriveSyncState(doc.id, DriveSyncState.SYNCING)
                var uploadResult = uploadOrConfirmExisting(token, doc, localFile)
                if (uploadResult.exceptionOrNull() is DriveAuthExpiredException) {
                    driveAuthManager.clearToken()
                    val refreshed = obtainDriveTokenInteractive { syncDocumentToCloud(doc) } ?: run {
                        repository.updateDriveSyncState(doc.id, DriveSyncState.ERROR)
                        return@launch
                    }
                    uploadResult = uploadOrConfirmExisting(refreshed, doc, localFile)
                }
                uploadResult.fold(
                    onSuccess = { fileId ->
                        repository.updateDriveSyncState(
                            docId = doc.id,
                            state = DriveSyncState.SYNCED,
                            driveFileId = fileId,
                            markSyncedNow = true
                        )
                        refreshStorageQuota(driveAuthManager.getCachedToken() ?: token)
                        emitSnackbar("Synced '${doc.filename}' to cloud")
                    },
                    onFailure = { err ->
                        repository.updateDriveSyncState(doc.id, DriveSyncState.ERROR)
                        emitSnackbar(err.localizedMessage ?: "Cloud sync failed")
                    }
                )
            } finally {
                syncingDocIds.remove(doc.id)
            }
        }
    }

    private suspend fun uploadOrConfirmExisting(
        token: String,
        doc: PdfDocument,
        localFile: java.io.File
    ): Result<String> {
        val existingId = doc.driveFileId
        if (!existingId.isNullOrBlank()) {
            val check = driveSyncRepository.cloudFileExists(token, existingId)
            if (check.getOrNull() == true) {
                return Result.success(existingId)
            }
            if (check.exceptionOrNull() is DriveAuthExpiredException) {
                return Result.failure(check.exceptionOrNull()!!)
            }
        }
        return driveSyncRepository.uploadPdf(token, localFile, doc.filename, doc.sha256Hash)
    }

    fun syncAllPendingToCloud() {
        if (_isBulkSyncing.value) return
        val cached = _cachedLocalFiles.value
        val pending = (documentsState.value as? UiState.Success)?.data
            ?.filter { doc ->
                !doc.trashed &&
                    doc.driveSyncState != DriveSyncState.SYNCED.name &&
                    !doc.localFilePath.isNullOrBlank() &&
                    (doc.localFilePath in cached || pdfStorageManager.fileExists(doc.localFilePath))
            }
            .orEmpty()
        if (pending.isEmpty()) {
            refreshStorageQuota(driveAuthManager.getCachedToken())
            emitSnackbar("All PDFs are already synced")
            return
        }
        viewModelScope.launch {
            _isBulkSyncing.value = true
            try {
                val token = obtainDriveTokenInteractive { syncAllPendingToCloud() } ?: return@launch
                var syncedCount = 0
                var failedCount = 0
                var authExpired = false
                for (doc in pending) {
                    val localFile = pdfStorageManager.getFile(doc.localFilePath) ?: continue
                    if (!syncingDocIds.add(doc.id)) continue
                    try {
                        repository.updateDriveSyncState(doc.id, DriveSyncState.SYNCING)
                        val res = uploadOrConfirmExisting(token, doc, localFile)
                        res.fold(
                            onSuccess = { fileId ->
                                repository.updateDriveSyncState(
                                    docId = doc.id,
                                    state = DriveSyncState.SYNCED,
                                    driveFileId = fileId,
                                    markSyncedNow = true
                                )
                                syncedCount++
                            },
                            onFailure = { err ->
                                Log.e(TAG, "Cloud sync failed for ${doc.filename}", err)
                                repository.updateDriveSyncState(doc.id, DriveSyncState.ERROR)
                                failedCount++
                                if (err is DriveAuthExpiredException) {
                                    driveAuthManager.clearToken()
                                    _cloudConnectionState.value = CloudConnectionState.DISCONNECTED
                                    authExpired = true
                                }
                            }
                        )
                    } finally {
                        syncingDocIds.remove(doc.id)
                    }
                    if (authExpired) break
                }
                if (!authExpired) refreshStorageQuota(token)
                when {
                    authExpired ->
                        emitSnackbar("Cloud session expired. Tap Connect & sync to continue (${FormatUtils.pluralize(syncedCount, "PDF")} synced).")
                    syncedCount > 0 && failedCount == 0 ->
                        emitSnackbar("Synced ${FormatUtils.pluralize(syncedCount, "PDF")} to cloud")
                    syncedCount > 0 ->
                        emitSnackbar("Synced ${FormatUtils.pluralize(syncedCount, "PDF")}; $failedCount failed")
                    else ->
                        emitSnackbar("Could not sync PDFs. Check your connection and Cloud Sync settings.")
                }
            } finally {
                _isBulkSyncing.value = false
            }
        }
    }

    fun freeLocalCache() {
        val cached = _cachedLocalFiles.value
        val syncedCached = (documentsState.value as? UiState.Success)?.data
            ?.filter { doc ->
                !doc.driveFileId.isNullOrBlank() &&
                    doc.driveSyncState == DriveSyncState.SYNCED.name &&
                    !doc.localFilePath.isNullOrBlank() &&
                    (doc.localFilePath in cached || pdfStorageManager.fileExists(doc.localFilePath))
            }
            .orEmpty()
        if (syncedCached.isEmpty()) {
            emitSnackbar("No synced local copies to clear")
            return
        }
        viewModelScope.launch {
            var freedBytes = 0L
            var clearedCount = 0
            syncedCached.forEach { doc ->
                val file = pdfStorageManager.getFile(doc.localFilePath)
                if (file != null) {
                    val size = file.length()
                    pdfStorageManager.deleteLocalFile(doc.localFilePath)
                    freedBytes += size
                    clearedCount++
                }
            }
            refreshCachedLocalFiles()
            emitSnackbar(
                "Cleared ${FormatUtils.pluralize(clearedCount, "cached file")} · Freed ${FormatUtils.formatFileSize(freedBytes)} on phone"
            )
        }
    }

    fun cancelCloudDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _cloudDownloadProgress.value = CloudDownloadProgress(active = false)
    }

    fun clearCloudSession() {
        quotaJob?.cancel()
        driveAuthManager.clearToken()
        driveSyncRepository.clearSession()
        _cloudConnectionState.value = CloudConnectionState.UNKNOWN
        _liveStorageQuota.value = LiveStorageQuota()
    }

    private fun isDocStillActive(docId: String): Boolean {
        val docs = (documentsState.value as? UiState.Success)?.data ?: return true
        val match = docs.firstOrNull { it.id == docId } ?: return false
        return !match.trashed && docId !in deletingDocIds
    }

    private fun syncNewUploadSilently(
        docId: String,
        localFileName: String,
        filename: String,
        sha256Hash: String
    ) {
        if (!syncingDocIds.add(docId)) return
        val localFile = pdfStorageManager.getFile(localFileName) ?: run {
            syncingDocIds.remove(docId)
            return
        }
        viewModelScope.launch {
            try {
                val token = tryObtainDriveTokenSilent() ?: return@launch
                if (!isDocStillActive(docId)) return@launch
                repository.updateDriveSyncState(docId, DriveSyncState.SYNCING)
                val res = driveSyncRepository.uploadPdf(token, localFile, filename, sha256Hash)
                res.fold(
                    onSuccess = { fileId ->
                        if (isDocStillActive(docId)) {
                            repository.updateDriveSyncState(
                                docId = docId,
                                state = DriveSyncState.SYNCED,
                                driveFileId = fileId,
                                markSyncedNow = true
                            )
                            refreshStorageQuota(token)
                        } else {
                            // Document was deleted/trashed while upload was in flight; clean up cloud copy.
                            driveSyncRepository.deleteFile(token, fileId)
                        }
                    },
                    onFailure = { err ->
                        Log.w(TAG, "Background cloud sync failed for $filename", err)
                        if (err is DriveAuthExpiredException) {
                            driveAuthManager.clearToken()
                            _cloudConnectionState.value = CloudConnectionState.DISCONNECTED
                        }
                        if (isDocStillActive(docId)) {
                            repository.updateDriveSyncState(docId, DriveSyncState.ERROR)
                        }
                    }
                )
            } finally {
                syncingDocIds.remove(docId)
            }
        }
    }

    private fun downloadFromCloudAndRun(doc: PdfDocument, onReady: suspend () -> Unit) {
        val driveFileId = doc.driveFileId ?: return
        downloadJob?.cancel()
        downloadJob = viewModelScope.launch {
            val token = obtainDriveTokenInteractive {
                downloadFromCloudAndRun(doc, onReady)
            } ?: return@launch
            _cloudDownloadProgress.value = CloudDownloadProgress(
                active = true,
                docId = doc.id,
                filename = doc.filename,
                bytesRead = 0L,
                totalBytes = doc.fileSizeBytes
            )
            try {
                val result = driveSyncRepository.downloadPdf(
                    accessToken = token,
                    driveFileId = driveFileId,
                    preferredLocalName = doc.localFilePath,
                    onProgress = { read, total ->
                        _cloudDownloadProgress.value = CloudDownloadProgress(
                            active = true,
                            docId = doc.id,
                            filename = doc.filename,
                            bytesRead = read,
                            totalBytes = if (total > 0L) total else doc.fileSizeBytes
                        )
                    }
                )
                result.fold(
                    onSuccess = { localName ->
                        if (localName != doc.localFilePath) {
                            repository.updateLocalFilePath(doc.id, localName)
                        }
                        _cachedLocalFiles.value = _cachedLocalFiles.value + localName
                        _cloudDownloadProgress.value = CloudDownloadProgress(active = false)
                        onReady()
                    },
                    onFailure = { err ->
                        _cloudDownloadProgress.value = CloudDownloadProgress(active = false)
                        if (err is DriveAuthExpiredException) {
                            driveAuthManager.clearToken()
                            _cloudConnectionState.value = CloudConnectionState.DISCONNECTED
                        }
                        emitSnackbar(err.localizedMessage ?: "Could not download PDF from cloud.")
                    }
                )
            } catch (e: CancellationException) {
                _cloudDownloadProgress.value = CloudDownloadProgress(active = false)
                throw e
            }
        }
    }

    private suspend fun tryObtainDriveTokenSilent(): String? {
        return when (val res = driveAuthManager.authorize()) {
            is DriveAuthResult.Authorized -> {
                _cloudConnectionState.value = CloudConnectionState.CONNECTED
                refreshStorageQuota(res.accessToken)
                res.accessToken
            }
            is DriveAuthResult.ResolutionRequired -> {
                _cloudConnectionState.value = CloudConnectionState.DISCONNECTED
                null
            }
            is DriveAuthResult.Error -> {
                _cloudConnectionState.value = CloudConnectionState.DISCONNECTED
                null
            }
        }
    }

    private suspend fun obtainDriveTokenInteractive(onAuthorizedRetry: () -> Unit): String? {
        return when (val res = driveAuthManager.authorize()) {
            is DriveAuthResult.Authorized -> {
                _cloudConnectionState.value = CloudConnectionState.CONNECTED
                refreshStorageQuota(res.accessToken)
                res.accessToken
            }
            is DriveAuthResult.ResolutionRequired -> {
                _cloudConnectionState.value = CloudConnectionState.DISCONNECTED
                pendingDriveAction = onAuthorizedRetry
                _pendingDriveResolution.tryEmit(res.pendingIntent)
                null
            }
            is DriveAuthResult.Error -> {
                _cloudConnectionState.value = CloudConnectionState.DISCONNECTED
                emitSnackbar(res.message)
                null
            }
        }
    }
}
