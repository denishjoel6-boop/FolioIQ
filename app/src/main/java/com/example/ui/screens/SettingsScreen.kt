package com.example.ui.screens

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.R
import com.example.core.FormatUtils
import com.example.core.getAppCheckDebugToken
import com.example.data.DEFAULT_QUOTA_BYTES
import com.example.data.DriveSyncState
import com.example.data.LiveStorageQuota
import com.example.data.PdfDocument
import com.example.data.ThemeMode
import com.example.data.UserProfile
import com.example.ui.CloudConnectionState
import com.example.ui.components.SegmentedStorageMeter
import com.example.ui.theme.MonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    profile: UserProfile?,
    documents: List<PdfDocument>,
    themeMode: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit,
    onMaxUploadChange: (Long) -> Unit,
    onSignOut: () -> Unit,
    onOpenTrash: (() -> Unit)? = null,
    cachedLocalFiles: Set<String> = emptySet(),
    liveStorageQuota: LiveStorageQuota = LiveStorageQuota(),
    cloudConnectionState: CloudConnectionState = CloudConnectionState.UNKNOWN,
    isBulkSyncing: Boolean = false,
    onConnectCloudSync: () -> Unit = {},
    onSyncPending: () -> Unit = {},
    onFreeLocalCache: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var confirmSignOut by remember { mutableStateOf(false) }

    val activeDocs = remember(documents) { documents.filter { !it.trashed } }
    val trashedDocs = remember(documents) { documents.filter { it.trashed } }
    val activeBytes = remember(activeDocs) { activeDocs.sumOf { it.fileSizeBytes } }
    val trashedBytes = remember(trashedDocs) { trashedDocs.sumOf { it.fileSizeBytes } }
    val quotaBytes = if (liveStorageQuota.loadedFromCloud) {
        liveStorageQuota.limitBytes.coerceAtLeast(1L)
    } else {
        (profile?.storageQuotaBytes ?: DEFAULT_QUOTA_BYTES).coerceAtLeast(1L)
    }
    val otherAccountUsedBytes = if (liveStorageQuota.loadedFromCloud) {
        (liveStorageQuota.usageBytes - activeBytes - trashedBytes).coerceAtLeast(0L)
    } else 0L
    val currentMaxMb = profile?.maxUploadMb ?: 25L

    val syncedCount = remember(activeDocs) { activeDocs.count { it.driveSyncState == DriveSyncState.SYNCED.name } }
    val pendingCount = remember(activeDocs) { activeDocs.count { it.driveSyncState != DriveSyncState.SYNCED.name } }
    val cachedSyncedCount = remember(documents, cachedLocalFiles) {
        documents.count {
            !it.driveFileId.isNullOrBlank() &&
                it.driveSyncState == DriveSyncState.SYNCED.name &&
                !it.localFilePath.isNullOrBlank() &&
                it.localFilePath in cachedLocalFiles
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Account card
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!profile?.photoUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = profile?.photoUrl,
                            contentDescription = "Profile photo",
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = CircleShape,
                            modifier = Modifier.size(56.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = profile?.displayName?.firstOrNull()?.uppercase() ?: "F",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = profile?.displayName ?: "FolioIQ User",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = profile?.email ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.CloudDone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "Signed in with Google",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                }
            }
        }

        // Theme preference
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Appearance", style = MaterialTheme.typography.titleMedium)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            val label = when (mode) {
                                ThemeMode.SYSTEM -> "System"
                                ThemeMode.LIGHT -> "Light"
                                ThemeMode.DARK -> "Dark"
                            }
                            FilterChip(
                                selected = themeMode == mode,
                                onClick = { onThemeChange(mode) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }

        // Storage & Upload Limit
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Storage & Uploads", style = MaterialTheme.typography.titleMedium)
                    }
                    SegmentedStorageMeter(
                        activeBytes = activeBytes,
                        trashedBytes = trashedBytes,
                        trashedCount = trashedDocs.size,
                        quotaBytes = quotaBytes,
                        otherAccountUsedBytes = otherAccountUsedBytes,
                        subtitlePrefix = "${activeDocs.size} active · ${trashedDocs.size} in Trash",
                        onOpenTrash = onOpenTrash
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("Maximum upload size per PDF", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(10L, 25L, 50L).forEach { mb ->
                            FilterChip(
                                selected = currentMaxMb == mb,
                                onClick = { onMaxUploadChange(mb) },
                                label = { Text("$mb MB") }
                            )
                        }
                    }
                }
            }
        }

        // Cloud Sync card
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val statusLabel = when (cloudConnectionState) {
                        CloudConnectionState.CONNECTED -> "Connected"
                        CloudConnectionState.DISCONNECTED -> "Not connected"
                        CloudConnectionState.UNKNOWN -> "Ready to connect"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (cloudConnectionState == CloudConnectionState.CONNECTED) {
                                    Icons.Filled.CloudDone
                                } else {
                                    Icons.Filled.CloudOff
                                },
                                contentDescription = null,
                                tint = if (cloudConnectionState == CloudConnectionState.CONNECTED) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Cloud Sync", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (cloudConnectionState == CloudConnectionState.CONNECTED) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    Text(
                        text = "$syncedCount synced · $pendingCount pending · $cachedSyncedCount cached locally",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (cloudConnectionState == CloudConnectionState.CONNECTED) {
                                    onSyncPending()
                                } else {
                                    onConnectCloudSync()
                                }
                            },
                            enabled = !isBulkSyncing,
                            modifier = Modifier.testTag("settings_cloud_sync_button")
                        ) {
                            if (isBulkSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Syncing…")
                            } else {
                                Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (cloudConnectionState == CloudConnectionState.CONNECTED) {
                                        if (pendingCount > 0) "Sync pending ($pendingCount)" else "All synced"
                                    } else {
                                        "Connect & sync"
                                    }
                                )
                            }
                        }
                        if (cachedSyncedCount > 0) {
                            OutlinedButton(
                                onClick = onFreeLocalCache,
                                modifier = Modifier.testTag("settings_free_cache_button")
                            ) {
                                Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Free local cache")
                            }
                        }
                    }
                }
            }
        }

        // Security & Architecture note
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Security, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                        Spacer(Modifier.width(8.dp))
                        Text("Security & Storage Architecture", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "• Metadata, folders, tags, share hashes, and AI results sync privately under your Google account in Cloud Firestore.\n" +
                            "• PDFs are validated by magic header (%PDF-), hashed with SHA-256, cached locally for offline reading, and backed up to private cloud storage when Cloud Sync is connected.\n" +
                            "• Gemini AI summarization, Q&A, and categorization run securely via Firebase AI Logic + App Check with zero embedded API keys.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (BuildConfig.DEBUG) {
                        val context = LocalContext.current
                        val debugToken = remember(context) { getAppCheckDebugToken(context) }
                        var tokenCopied by remember(debugToken) { mutableStateOf(false) }
                        if (!debugToken.isNullOrBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Debug App Check token",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                text = debugToken,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            OutlinedButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val clip = ClipData.newPlainText("App Check debug token", debugToken)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        clip.description.extras = PersistableBundle().apply {
                                            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                                        }
                                    }
                                    clipboard.setPrimaryClip(clip)
                                    tokenCopied = true
                                },
                                modifier = Modifier.testTag("settings_copy_appcheck_token_button")
                            ) {
                                Icon(
                                    imageVector = if (tokenCopied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (tokenCopied) "Token copied" else "Copy debug token")
                            }
                        }
                    }
                }
            }
        }

        // Sign Out
        item {
            OutlinedButton(
                onClick = { confirmSignOut = true },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("sign_out_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Sign out")
            }
        }
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("Sign out of FolioIQ?") },
            text = { Text("Your cloud-synced folders, metadata, and AI summaries will stay safe under your Google account.") },
            confirmButton = {
                Button(
                    onClick = { confirmSignOut = false; onSignOut() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Sign out")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}
