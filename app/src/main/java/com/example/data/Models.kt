package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ThemeMode {
    SYSTEM, LIGHT, DARK;

    companion object {
        fun fromRaw(raw: String?): ThemeMode =
            entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

enum class SharePermission {
    VIEW_ONLY, DOWNLOAD;

    companion object {
        fun fromRaw(raw: String?): SharePermission =
            entries.firstOrNull { it.name == raw } ?: VIEW_ONLY
    }
}

enum class AiResultType {
    SUMMARY_SHORT, SUMMARY_DETAILED, CATEGORY;

    companion object {
        fun fromRaw(raw: String?): AiResultType =
            entries.firstOrNull { it.name == raw } ?: SUMMARY_SHORT
    }
}

enum class DriveSyncState {
    LOCAL_ONLY, SYNCING, SYNCED, ERROR;

    companion object {
        fun fromRaw(raw: String?): DriveSyncState =
            entries.firstOrNull { it.name == raw } ?: LOCAL_ONLY
    }
}

const val DEFAULT_QUOTA_BYTES = 16_106_127_360L // 15 GB per account

enum class SortField(val label: String) {
    UPDATED_DESC("Newest"),
    NAME_ASC("Name A–Z"),
    SIZE_DESC("Largest")
}

enum class AppDestination(val label: String) {
    DASHBOARD("Dashboard"),
    MY_DOCUMENTS("My Documents"),
    RECENT("Recent"),
    STARRED("Starred"),
    SHARED("Shared"),
    FOLDERS("Folders"),
    TRASH("Trash"),
    SETTINGS("Settings")
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    val themeMode: String = ThemeMode.SYSTEM.name,
    val maxUploadMb: Long = 25L,
    val storageQuotaBytes: Long = DEFAULT_QUOTA_BYTES, // 15 GB default
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Folder(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val parentFolderId: String? = null,
    val colorHex: String? = "#1554F9",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PdfDocument(
    @DocumentId val id: String = "",
    val userId: String = "",
    val filename: String = "",
    val storageKey: String = "",
    val localFilePath: String? = null,
    val fileSizeBytes: Long = 0L,
    val pageCount: Long = 0L,
    val mimeType: String = "application/pdf",
    val folderId: String? = null,
    val description: String? = null,
    val tags: List<String> = emptyList(),
    val category: String? = null,
    val suggestedCategory: String? = null,
    val starred: Boolean = false,
    val trashed: Boolean = false,
    val trashedAt: Timestamp? = null,
    val sha256Hash: String? = null,
    val driveFileId: String? = null,
    val driveSyncState: String = DriveSyncState.LOCAL_ONLY.name,
    val driveSyncedAt: Timestamp? = null,
    val lastOpenedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AiDocumentResult(
    @DocumentId val id: String = "",
    val userId: String = "",
    val documentId: String = "",
    val resultType: String = AiResultType.SUMMARY_SHORT.name,
    val content: String = "",
    val modelName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val documentId: String = "",
    val role: String = "USER",
    val text: String = "",
    val pageRefs: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DocumentShare(
    @DocumentId val id: String = "",
    val userId: String = "",
    val documentId: String = "",
    val documentFilename: String = "",
    val recipientEmail: String? = null,
    val permission: String = SharePermission.VIEW_ONLY.name,
    val tokenHash: String = "",
    val revoked: Boolean = false,
    val expiresAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
