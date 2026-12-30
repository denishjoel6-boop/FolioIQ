package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.FormatUtils
import com.example.core.PdfStorageManager
import com.example.data.DriveSyncState
import com.example.data.Folder
import com.example.data.PdfDocument
import com.example.data.SharePermission
import com.example.ui.CreatedShareDialogState
import com.example.ui.UploadProgress
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.PdfBadgeRed
import com.example.ui.theme.PdfBadgeRedSoft
import com.example.ui.theme.StarAmber

@Composable
fun PdfThumbnail(
    localFileName: String?,
    pdfStorageManager: PdfStorageManager,
    modifier: Modifier = Modifier,
    targetWidthPx: Int = 360
) {
    var bitmap by remember(localFileName) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(localFileName) {
        if (!localFileName.isNullOrBlank()) {
            bitmap = pdfStorageManager.renderThumbnail(localFileName, targetWidthPx)
        } else {
            bitmap = null
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        val rendered = bitmap
        if (rendered != null && !rendered.isRecycled) {
            Image(
                bitmap = rendered.asImageBitmap(),
                contentDescription = stringResource(R.string.desc_pdf_page),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter
            )
        } else {
            Surface(
                color = PdfBadgeRedSoft,
                shape = RoundedCornerShape(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.PictureAsPdf,
                    contentDescription = null,
                    tint = PdfBadgeRed,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(22.dp)
                )
            }
        }
    }
}

@Composable
fun UploadProgressBanner(
    progress: UploadProgress,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!progress.active) return
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = progress.currentFile,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(4.dp))
                )
            }
            IconButton(
                onClick = onCancel,
                modifier = Modifier.testTag("cancel_upload_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.action_cancel),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

@Composable
fun EmptyVaultState(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_empty_vault_1798573302681)
    } else null

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AsyncImage(
            model = R.drawable.img_empty_vault_1798573302681,
            contentDescription = stringResource(R.string.desc_empty_vault),
            placeholder = previewPainter,
            error = previewPainter,
            modifier = Modifier
                .fillMaxWidth(0.72f)
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(24.dp)),
            contentScale = ContentScale.Crop
        )
        Spacer(Modifier.height(20.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onAction,
                modifier = Modifier.testTag("empty_state_action_button")
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun DocumentListCard(
    doc: PdfDocument,
    folderName: String?,
    isDuplicate: Boolean,
    pdfStorageManager: PdfStorageManager,
    onOpen: () -> Unit,
    onToggleStar: () -> Unit,
    onAskAi: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onEditMetadata: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onInfo: () -> Unit,
    onTrash: () -> Unit,
    onRestore: () -> Unit = {},
    onPermanentDelete: () -> Unit = {},
    onSyncToCloud: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val syncState = DriveSyncState.fromRaw(doc.driveSyncState)
    val isCached = remember(doc.localFilePath) { pdfStorageManager.fileExists(doc.localFilePath) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .testTag("document_card_${doc.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PdfThumbnail(
                localFileName = doc.localFilePath,
                pdfStorageManager = pdfStorageManager,
                modifier = Modifier
                    .width(52.dp)
                    .height(68.dp),
                targetWidthPx = 220
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.filename,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = FormatUtils.formatFileSize(doc.fileSizeBytes),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("·", color = MaterialTheme.colorScheme.outline)
                    Text(
                        text = "${doc.pageCount}p",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("·", color = MaterialTheme.colorScheme.outline)
                    Text(
                        text = FormatUtils.formatRelative(doc.updatedAt ?: doc.createdAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (!doc.trashed) {
                        CloudSyncStatusPill(
                            syncState = syncState,
                            isCachedLocally = isCached,
                            onAction = if (syncState != DriveSyncState.SYNCED && syncState != DriveSyncState.SYNCING && isCached) {
                                onSyncToCloud
                            } else null
                        )
                    }
                    if (!doc.category.isNullOrBlank()) {
                        MetaPill(
                            text = doc.category,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    if (!folderName.isNullOrBlank()) {
                        MetaPill(
                            text = folderName,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isDuplicate) {
                        MetaPill(
                            text = "Duplicate",
                            containerColor = Color(0xFFFEF3C7),
                            contentColor = Color(0xFF92400E)
                        )
                    }
                }
            }
            if (!doc.trashed) {
                IconButton(
                    onClick = onToggleStar,
                    modifier = Modifier.testTag("star_doc_${doc.id}")
                ) {
                    Icon(
                        imageVector = if (doc.starred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = stringResource(R.string.desc_star_doc),
                        tint = if (doc.starred) StarAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.testTag("menu_doc_${doc.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.desc_more_options),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DocumentOverflowMenu(
                    expanded = menuExpanded,
                    isTrashed = doc.trashed,
                    onDismiss = { menuExpanded = false },
                    onAskAi = onAskAi,
                    onRename = onRename,
                    onMove = onMove,
                    onEditMetadata = onEditMetadata,
                    onShare = onShare,
                    onExport = onExport,
                    onInfo = onInfo,
                    onTrash = onTrash,
                    onRestore = onRestore,
                    onPermanentDelete = onPermanentDelete,
                    showSyncAction = !doc.trashed && syncState != DriveSyncState.SYNCED && isCached,
                    onSyncToCloud = onSyncToCloud
                )
            }
        }
    }
}

@Composable
fun DocumentGridCard(
    doc: PdfDocument,
    isDuplicate: Boolean,
    pdfStorageManager: PdfStorageManager,
    onOpen: () -> Unit,
    onToggleStar: () -> Unit,
    onAskAi: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onEditMetadata: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onInfo: () -> Unit,
    onTrash: () -> Unit,
    onRestore: () -> Unit = {},
    onPermanentDelete: () -> Unit = {},
    onSyncToCloud: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val syncState = DriveSyncState.fromRaw(doc.driveSyncState)
    val isCached = remember(doc.localFilePath) { pdfStorageManager.fileExists(doc.localFilePath) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .testTag("document_grid_card_${doc.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.85f)
            ) {
                PdfThumbnail(
                    localFileName = doc.localFilePath,
                    pdfStorageManager = pdfStorageManager,
                    modifier = Modifier.fillMaxSize(),
                    targetWidthPx = 420
                )
                if (isDuplicate) {
                    MetaPill(
                        text = "Dup",
                        containerColor = Color(0xFFFEF3C7),
                        contentColor = Color(0xFF92400E),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                    )
                }
                if (!doc.trashed) {
                    IconButton(
                        onClick = onToggleStar,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .testTag("star_grid_doc_${doc.id}")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (doc.starred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                contentDescription = stringResource(R.string.desc_star_doc),
                                tint = if (doc.starred) StarAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc.filename,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${FormatUtils.formatFileSize(doc.fileSizeBytes)} · ${doc.pageCount}p",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    if (!doc.trashed) {
                        Spacer(Modifier.height(4.dp))
                        CloudSyncStatusPill(
                            syncState = syncState,
                            isCachedLocally = isCached,
                            onAction = if (syncState != DriveSyncState.SYNCED && syncState != DriveSyncState.SYNCING && isCached) {
                                onSyncToCloud
                            } else null
                        )
                    }
                }
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("menu_grid_doc_${doc.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.desc_more_options),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DocumentOverflowMenu(
                        expanded = menuExpanded,
                        isTrashed = doc.trashed,
                        onDismiss = { menuExpanded = false },
                        onAskAi = onAskAi,
                        onRename = onRename,
                        onMove = onMove,
                        onEditMetadata = onEditMetadata,
                        onShare = onShare,
                        onExport = onExport,
                        onInfo = onInfo,
                        onTrash = onTrash,
                        onRestore = onRestore,
                        onPermanentDelete = onPermanentDelete,
                        showSyncAction = !doc.trashed && syncState != DriveSyncState.SYNCED && isCached,
                        onSyncToCloud = onSyncToCloud
                    )
                }
            }
        }
    }
}

@Composable
private fun DocumentOverflowMenu(
    expanded: Boolean,
    isTrashed: Boolean,
    onDismiss: () -> Unit,
    onAskAi: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onEditMetadata: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onInfo: () -> Unit,
    onTrash: () -> Unit,
    onRestore: () -> Unit,
    onPermanentDelete: () -> Unit,
    showSyncAction: Boolean = false,
    onSyncToCloud: () -> Unit = {}
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (isTrashed) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_restore)) },
                leadingIcon = { Icon(Icons.Filled.RestoreFromTrash, contentDescription = null) },
                onClick = { onDismiss(); onRestore() }
            )
            DropdownMenuItem(
                text = { Text("Delete permanently", color = MaterialTheme.colorScheme.error) },
                leadingIcon = {
                    Icon(
                        Icons.Filled.DeleteForever,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                onClick = { onDismiss(); onPermanentDelete() }
            )
        } else {
            DropdownMenuItem(
                text = { Text("Ask AI Assistant") },
                leadingIcon = {
                    Icon(
                        Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                onClick = { onDismiss(); onAskAi() }
            )
            if (showSyncAction) {
                DropdownMenuItem(
                    text = { Text("Sync to cloud") },
                    leadingIcon = {
                        Icon(
                            Icons.Filled.CloudUpload,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    onClick = { onDismiss(); onSyncToCloud() }
                )
            }
            DropdownMenuItem(
                text = { Text("Share") },
                leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                onClick = { onDismiss(); onShare() }
            )
            DropdownMenuItem(
                text = { Text("Export / Download") },
                leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                onClick = { onDismiss(); onExport() }
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Rename") },
                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                onClick = { onDismiss(); onRename() }
            )
            DropdownMenuItem(
                text = { Text("Move to folder") },
                leadingIcon = { Icon(Icons.Filled.DriveFileMove, contentDescription = null) },
                onClick = { onDismiss(); onMove() }
            )
            DropdownMenuItem(
                text = { Text("Tags & category") },
                leadingIcon = { Icon(Icons.Filled.Description, contentDescription = null) },
                onClick = { onDismiss(); onEditMetadata() }
            )
            DropdownMenuItem(
                text = { Text("Document info") },
                leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
                onClick = { onDismiss(); onInfo() }
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Move to Trash") },
                leadingIcon = {
                    Icon(
                        Icons.Filled.DeleteOutline,
                        contentDescription = null
                    )
                },
                onClick = { onDismiss(); onTrash() }
            )
            DropdownMenuItem(
                text = { Text("Delete permanently", color = MaterialTheme.colorScheme.error) },
                leadingIcon = {
                    Icon(
                        Icons.Filled.DeleteForever,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                onClick = { onDismiss(); onPermanentDelete() }
            )
        }
    }
}

@Composable
fun MetaPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = containerColor,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

// --- Shared Dialogs ---

@Composable
fun RenameDialog(
    title: String,
    initialValue: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { if (it.length <= 180) value = it },
                singleLine = true,
                label = { Text("Name") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rename_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(value.trim()) },
                enabled = value.trim().isNotEmpty(),
                modifier = Modifier.testTag("rename_confirm_button")
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun MoveToFolderDialog(
    doc: PdfDocument,
    folders: List<Folder>,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit
) {
    var selectedId by remember(doc.folderId) { mutableStateOf(doc.folderId) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move '${doc.filename}'") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedId = null }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = selectedId == null, onClick = { selectedId = null })
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Filled.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(8.dp))
                    Text("Root (No folder)")
                }
                folders.forEach { folder ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedId = folder.id }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selectedId == folder.id, onClick = { selectedId = folder.id })
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            Icons.Filled.Folder,
                            contentDescription = null,
                            tint = parseHexColor(folder.colorHex, MaterialTheme.colorScheme.primary)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSelect(selectedId) }) { Text("Move here") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditMetadataDialog(
    doc: PdfDocument,
    onDismiss: () -> Unit,
    onSave: (description: String?, tags: List<String>, category: String?) -> Unit
) {
    var description by remember(doc.id) { mutableStateOf(doc.description.orEmpty()) }
    var tagsText by remember(doc.id) { mutableStateOf(doc.tags.joinToString(", ")) }
    var category by remember(doc.id) { mutableStateOf(doc.category) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tags & category") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Category", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FormatUtils.defaultCategories.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = if (category == cat) null else cat },
                            label = { Text(cat) }
                        )
                    }
                }
                OutlinedTextField(
                    value = tagsText,
                    onValueChange = { tagsText = it },
                    label = { Text("Tags (comma-separated)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { if (it.length <= 500) description = it },
                    label = { Text("Description / Notes") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val tags = tagsText.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    onSave(description.takeIf { it.isNotBlank() }, tags, category)
                }
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
fun DocumentInfoDialog(
    doc: PdfDocument,
    folderName: String?,
    localExists: Boolean,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Document details") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                InfoRow("Filename", doc.filename)
                InfoRow("Type", "PDF Document (${doc.mimeType})")
                InfoRow("Size", FormatUtils.formatFileSize(doc.fileSizeBytes))
                InfoRow("Pages", doc.pageCount.toString())
                InfoRow("Folder", folderName ?: "Root")
                InfoRow("Category", doc.category ?: "Unassigned")
                InfoRow("Tags", if (doc.tags.isEmpty()) "None" else doc.tags.joinToString(", "))
                InfoRow("Uploaded", FormatUtils.formatDateTime(doc.createdAt))
                InfoRow("Modified", FormatUtils.formatDateTime(doc.updatedAt))
                InfoRow("Device copy", if (localExists) "Available offline" else "Metadata synced only")
                if (!doc.sha256Hash.isNullOrBlank()) {
                    InfoRow("SHA-256", "${doc.sha256Hash.take(16)}…")
                }
                if (!doc.description.isNullOrBlank()) {
                    InfoRow("Notes", doc.description)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(96.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateShareDialog(
    doc: PdfDocument,
    onDismiss: () -> Unit,
    onCreate: (recipientEmail: String?, permission: SharePermission, expirationDays: Int?) -> Unit,
    onSystemSharePdf: () -> Unit
) {
    var email by remember { mutableStateOf("") }
    var permission by remember { mutableStateOf(SharePermission.VIEW_ONLY) }
    var expirationDays by remember { mutableStateOf<Int?>(7) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share '${doc.filename}'") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Generate a hashed, expiring share token record or send the PDF directly via Android Share.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Recipient email (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Permission", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = permission == SharePermission.VIEW_ONLY,
                        onClick = { permission = SharePermission.VIEW_ONLY },
                        label = { Text("View only") }
                    )
                    FilterChip(
                        selected = permission == SharePermission.DOWNLOAD,
                        onClick = { permission = SharePermission.DOWNLOAD },
                        label = { Text("Can download") }
                    )
                }
                Text("Link expiration", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(1 to "24h", 7 to "7d", 30 to "30d", null to "Never").forEach { (days, label) ->
                        FilterChip(
                            selected = expirationDays == days,
                            onClick = { expirationDays = days },
                            label = { Text(label) }
                        )
                    }
                }
                OutlinedButton(
                    onClick = onSystemSharePdf,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Send PDF file directly")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(email.takeIf { it.isNotBlank() }, permission, expirationDays) },
                modifier = Modifier.testTag("create_share_confirm_button")
            ) {
                Text("Create link")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
fun CreatedShareResultDialog(
    state: CreatedShareDialogState,
    onCopy: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share link created") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Only the SHA-256 token hash is stored in Firestore. Copy this link now — the raw token won't be shown again.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.shareLink,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onCopy(state.shareLink) }) {
                            Icon(
                                Icons.Filled.ContentCopy,
                                contentDescription = stringResource(R.string.desc_copy_link)
                            )
                        }
                    }
                }
                Text(
                    "${if (state.permission == SharePermission.DOWNLOAD) "Download allowed" else "View only"} · ${state.expiresLabel}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCopy(state.shareLink); onDismiss() },
                colors = ButtonDefaults.buttonColors()
            ) {
                Text("Copy & done")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}

@Composable
fun ConfirmPermanentDeleteDialog(
    doc: PdfDocument,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val sizeLabel = FormatUtils.formatFileSize(doc.fileSizeBytes)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.DeleteForever,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = { Text("Delete permanently?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "'${doc.filename}' will be removed permanently along with its local PDF file, saved AI summaries, and chat history.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Frees $sizeLabel immediately. This cannot be undone.",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("confirm_permanent_delete_button")
            ) {
                Text("Delete permanently")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SegmentedStorageMeter(
    activeBytes: Long,
    trashedBytes: Long,
    trashedCount: Int,
    quotaBytes: Long,
    title: String = "Vault storage used",
    subtitlePrefix: String? = null,
    onOpenTrash: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val safeQuota = quotaBytes.coerceAtLeast(1L)
    val safeActive = activeBytes.coerceAtLeast(0L)
    val safeTrashed = trashedBytes.coerceAtLeast(0L)
    val totalUsed = safeActive + safeTrashed
    val freeBytes = (safeQuota - totalUsed).coerceAtLeast(0L)

    val rawActiveFraction = (safeActive.toFloat() / safeQuota.toFloat()).coerceIn(0f, 1f)
    val rawTrashedFraction = (safeTrashed.toFloat() / safeQuota.toFloat()).coerceIn(0f, (1f - rawActiveFraction).coerceAtLeast(0f))
    val usedPercent = ((totalUsed.toFloat() / safeQuota.toFloat()) * 100f).toInt().coerceIn(0, 100)

    val activeFraction by animateFloatAsState(
        targetValue = rawActiveFraction,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "active_storage_fraction"
    )
    val trashedFraction by animateFloatAsState(
        targetValue = rawTrashedFraction,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "trashed_storage_fraction"
    )

    val activeColor = MaterialTheme.colorScheme.primary
    val trashColor = MaterialTheme.colorScheme.error
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = subtitlePrefix ?: title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${FormatUtils.formatFileSize(totalUsed)} / ${FormatUtils.formatFileSize(safeQuota)}",
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(6.dp))
        ) {
            drawRect(color = trackColor, size = size)
            val activeWidth = (size.width * activeFraction).coerceIn(0f, size.width)
            if (activeWidth > 0f) {
                drawRect(
                    color = activeColor,
                    topLeft = Offset.Zero,
                    size = Size(width = activeWidth, height = size.height)
                )
            }
            val trashedWidth = (size.width * trashedFraction).coerceIn(0f, size.width - activeWidth)
            if (trashedWidth > 0f) {
                drawRect(
                    color = trashColor,
                    topLeft = Offset(x = activeWidth, y = 0f),
                    size = Size(width = trashedWidth, height = size.height)
                )
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            StorageLegendItem(
                color = activeColor,
                label = "Active · ${FormatUtils.formatFileSize(safeActive)}"
            )
            StorageLegendItem(
                color = if (trashedCount > 0 || safeTrashed > 0L) trashColor else trackColor,
                label = if (trashedCount > 0) {
                    "Trash · ${FormatUtils.formatFileSize(safeTrashed)} ($trashedCount)"
                } else {
                    "Trash · 0 B"
                },
                emphasize = trashedCount > 0 || safeTrashed > 0L
            )
            StorageLegendItem(
                color = trackColor,
                label = "Free · ${FormatUtils.formatFileSize(freeBytes)}"
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (trashedCount > 0) {
                    "$usedPercent% used · Empty Trash to reclaim ${FormatUtils.formatFileSize(safeTrashed)}"
                } else {
                    "$usedPercent% of available storage used"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (trashedCount > 0 && onOpenTrash != null) {
                TextButton(
                    onClick = onOpenTrash,
                    modifier = Modifier.testTag("storage_open_trash_button")
                ) {
                    Text("Open Trash")
                }
            }
        }
    }
}

@Composable
private fun StorageLegendItem(
    color: Color,
    label: String,
    emphasize: Boolean = false
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
            color = if (emphasize) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
fun CloudSyncStatusPill(
    syncState: DriveSyncState,
    isCachedLocally: Boolean,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val (label, icon, container, content) = when {
        syncState == DriveSyncState.SYNCED && isCachedLocally -> Quad(
            "Synced",
            Icons.Filled.CloudDone,
            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
            MaterialTheme.colorScheme.onTertiaryContainer
        )
        syncState == DriveSyncState.SYNCED && !isCachedLocally -> Quad(
            "In cloud",
            Icons.Filled.CloudQueue,
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        syncState == DriveSyncState.SYNCING -> Quad(
            "Syncing…",
            Icons.Filled.CloudUpload,
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        syncState == DriveSyncState.ERROR -> Quad(
            "Retry sync",
            Icons.Filled.CloudOff,
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
        else -> Quad(
            "Local only",
            Icons.Filled.CloudUpload,
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    val pillModifier = if (onAction != null) {
        modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onAction)
    } else {
        modifier
    }
    Surface(
        color = container,
        shape = RoundedCornerShape(8.dp),
        modifier = pillModifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = content,
                maxLines = 1
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
fun CloudDownloadDialog(
    filename: String,
    bytesRead: Long,
    totalBytes: Long,
    onCancel: () -> Unit
) {
    val progressFraction = if (totalBytes > 0L) {
        (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
    } else null

    AlertDialog(
        onDismissRequest = onCancel,
        icon = {
            Icon(
                imageVector = Icons.Filled.CloudQueue,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("Downloading PDF") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = filename,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (progressFraction != null) {
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                    Text(
                        text = "${FormatUtils.formatFileSize(bytesRead)} / ${FormatUtils.formatFileSize(totalBytes)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

fun parseHexColor(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: Exception) {
        fallback
    }
}
