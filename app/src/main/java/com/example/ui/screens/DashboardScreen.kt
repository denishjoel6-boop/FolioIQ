package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.FormatUtils
import com.example.core.PdfStorageManager
import com.example.data.AppDestination
import com.example.data.DocumentShare
import com.example.data.Folder
import com.example.data.PdfDocument
import com.example.data.UserProfile
import com.example.ui.components.DocumentListCard
import com.example.ui.components.EmptyVaultState
import com.example.ui.components.PdfThumbnail
import com.example.ui.components.parseHexColor
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StarAmber
import com.google.firebase.Timestamp

@Composable
fun DashboardScreen(
    profile: UserProfile?,
    documents: List<PdfDocument>,
    folders: List<Folder>,
    shares: List<DocumentShare>,
    pdfStorageManager: PdfStorageManager,
    onUploadClick: () -> Unit,
    onCreateFolderClick: () -> Unit,
    onSearchClick: () -> Unit,
    onOpenDocument: (PdfDocument) -> Unit,
    onOpenFolder: (String) -> Unit,
    onNavigate: (AppDestination) -> Unit,
    onToggleStar: (PdfDocument) -> Unit,
    onAskAi: (PdfDocument) -> Unit,
    onRename: (PdfDocument) -> Unit,
    onMove: (PdfDocument) -> Unit,
    onEditMetadata: (PdfDocument) -> Unit,
    onShare: (PdfDocument) -> Unit,
    onExport: (PdfDocument) -> Unit,
    onInfo: (PdfDocument) -> Unit,
    onTrash: (PdfDocument) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeDocs = remember(documents) { documents.filter { !it.trashed } }
    val totalBytes = remember(documents) { documents.sumOf { it.fileSizeBytes } }
    val quotaBytes = (profile?.storageQuotaBytes ?: 104_857_600L).coerceAtLeast(1L)
    val usageFraction = (totalBytes.toFloat() / quotaBytes.toFloat()).coerceIn(0f, 1f)
    val starredCount = remember(activeDocs) { activeDocs.count { it.starred } }
    val activeShareCount = remember(shares) { shares.count { !it.revoked } }
    val recentlyOpened = remember(activeDocs) {
        activeDocs.filter { it.lastOpenedAt != null }
            .sortedByDescending { it.lastOpenedAt ?: Timestamp(0, 0) }
            .take(5)
    }
    val recentUploads = remember(activeDocs) {
        activeDocs.sortedByDescending { it.createdAt ?: Timestamp(0, 0) }.take(6)
    }
    val folderMap = remember(folders) { folders.associateBy { it.id } }
    val duplicateHashes = remember(activeDocs) {
        activeDocs.mapNotNull { it.sha256Hash?.takeIf { h -> h.isNotBlank() } }
            .groupingBy { it }
            .eachCount()
            .filterValues { it > 1 }
            .keys
    }
    val firstName = profile?.displayName?.trim()?.split(" ")?.firstOrNull()?.takeIf { it.isNotBlank() } ?: "there"

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Greeting Hero Header
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.82f),
                                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.85f)
                                )
                            )
                        )
                        .padding(20.dp)
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Welcome back, $firstName",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "${activeDocs.size} PDFs · ${folders.size} folders · AI ready",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.86f)
                                )
                            }
                            if (!profile?.photoUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = profile.photoUrl,
                                    contentDescription = "Account avatar",
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .clickable { onNavigate(AppDestination.SETTINGS) }
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        // Search bar shortcut
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clickable(onClick = onSearchClick)
                                .testTag("dashboard_search_bar")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = "Search PDFs, folders, tags...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick Actions Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onUploadClick,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("dashboard_upload_button")
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Upload PDF", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onCreateFolderClick,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("dashboard_new_folder_button")
                ) {
                    Icon(Icons.Filled.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("New folder", maxLines = 1)
                }
            }
        }

        // KPI Metrics Strip + Storage Meter
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiStatCard(
                        icon = Icons.Filled.Description,
                        label = "Documents",
                        value = activeDocs.size.toString(),
                        accent = MaterialTheme.colorScheme.primary,
                        onClick = { onNavigate(AppDestination.MY_DOCUMENTS) },
                        modifier = Modifier.weight(1f)
                    )
                    KpiStatCard(
                        icon = Icons.Filled.Star,
                        label = "Starred",
                        value = starredCount.toString(),
                        accent = StarAmber,
                        onClick = { onNavigate(AppDestination.STARRED) },
                        modifier = Modifier.weight(1f)
                    )
                    KpiStatCard(
                        icon = Icons.Filled.Share,
                        label = "Active links",
                        value = activeShareCount.toString(),
                        accent = MaterialTheme.colorScheme.tertiary,
                        onClick = { onNavigate(AppDestination.SHARED) },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Storage Indicator Card
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Vault storage used",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${FormatUtils.formatFileSize(totalBytes)} / ${FormatUtils.formatFileSize(quotaBytes)}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { usageFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(6.dp))
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "${(usageFraction * 100).toInt()}% of workspace quota · PDFs stored privately on device with cloud-synced metadata",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Folder Overview Row
        item {
            SectionHeader(
                title = "Folders",
                actionLabel = "See all",
                onAction = { onNavigate(AppDestination.FOLDERS) }
            )
            Spacer(Modifier.height(8.dp))
            if (folders.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onCreateFolderClick)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Create your first folder to group PDFs by project or class",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(folders.take(8), key = { it.id }) { folder ->
                        val count = activeDocs.count { it.folderId == folder.id }
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .width(156.dp)
                                .clickable { onOpenFolder(folder.id) }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Icon(
                                    Icons.Filled.Folder,
                                    contentDescription = null,
                                    tint = parseHexColor(folder.colorHex, MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = folder.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$count file${if (count == 1) "" else "s"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Recently Opened Horizontal Strip
        if (recentlyOpened.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Recently opened",
                    actionLabel = "View all",
                    onAction = { onNavigate(AppDestination.RECENT) }
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(recentlyOpened, key = { it.id }) { doc ->
                        Card(
                            modifier = Modifier
                                .width(136.dp)
                                .clickable { onOpenDocument(doc) },
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                PdfThumbnail(
                                    localFileName = doc.localFilePath,
                                    pdfStorageManager = pdfStorageManager,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(110.dp),
                                    targetWidthPx = 280
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = doc.filename,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = FormatUtils.formatRelative(doc.lastOpenedAt),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // Recent Uploads List
        item {
            SectionHeader(
                title = "Recent uploads",
                actionLabel = if (activeDocs.isNotEmpty()) "All files" else null,
                onAction = { onNavigate(AppDestination.MY_DOCUMENTS) }
            )
        }

        if (recentUploads.isEmpty()) {
            item {
                EmptyVaultState(
                    title = "Your PDF vault is ready",
                    subtitle = "Upload your first PDF to preview pages natively, organize into folders, and ask Gemini for instant summaries.",
                    actionLabel = "Upload PDF",
                    onAction = onUploadClick
                )
            }
        } else {
            items(recentUploads, key = { it.id }) { doc ->
                DocumentListCard(
                    doc = doc,
                    folderName = doc.folderId?.let { folderMap[it]?.name },
                    isDuplicate = !doc.sha256Hash.isNullOrBlank() && doc.sha256Hash in duplicateHashes,
                    pdfStorageManager = pdfStorageManager,
                    onOpen = { onOpenDocument(doc) },
                    onToggleStar = { onToggleStar(doc) },
                    onAskAi = { onAskAi(doc) },
                    onRename = { onRename(doc) },
                    onMove = { onMove(doc) },
                    onEditMetadata = { onEditMetadata(doc) },
                    onShare = { onShare(doc) },
                    onExport = { onExport(doc) },
                    onInfo = { onInfo(doc) },
                    onTrash = { onTrash(doc) }
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun KpiStatCard(
    icon: ImageVector,
    label: String,
    value: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
