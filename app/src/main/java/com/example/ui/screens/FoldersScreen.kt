package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.FormatUtils
import com.example.core.PdfStorageManager
import com.example.data.Folder
import com.example.data.PdfDocument
import com.example.ui.components.DocumentListCard
import com.example.ui.components.EmptyVaultState
import com.example.ui.components.RenameDialog
import com.example.ui.components.parseHexColor

@Composable
fun FoldersScreen(
    folders: List<Folder>,
    documents: List<PdfDocument>,
    activeFolderId: String?,
    cachedLocalFiles: Set<String>,
    pdfStorageManager: PdfStorageManager,
    onSelectFolder: (String?) -> Unit,
    onCreateFolder: (name: String, parentFolderId: String?, colorHex: String?) -> Unit,
    onRenameFolder: (folderId: String, newName: String) -> Unit,
    onDeleteFolder: (folder: Folder, moveDocsToTrash: Boolean) -> Unit,
    onUploadIntoFolder: (String?) -> Unit,
    onOpenDocument: (PdfDocument) -> Unit,
    onToggleStar: (PdfDocument) -> Unit,
    onAskAi: (PdfDocument) -> Unit,
    onRenameDoc: (PdfDocument) -> Unit,
    onMoveDoc: (PdfDocument) -> Unit,
    onEditMetadata: (PdfDocument) -> Unit,
    onShareDoc: (PdfDocument) -> Unit,
    onExportDoc: (PdfDocument) -> Unit,
    onInfoDoc: (PdfDocument) -> Unit,
    onTrashDoc: (PdfDocument) -> Unit,
    onPermanentDeleteDoc: (PdfDocument) -> Unit,
    onSyncToCloudDoc: (PdfDocument) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val activeDocs = remember(documents) { documents.filter { !it.trashed } }
    val folderMap = remember(folders) { folders.associateBy { it.id } }
    val activeFolder = activeFolderId?.let { folderMap[it] }

    BackHandler(enabled = activeFolder != null) {
        onSelectFolder(activeFolder?.parentFolderId)
    }

    val breadcrumbs = remember(activeFolder, folderMap) {
        val list = mutableListOf<Folder>()
        var cursor = activeFolder
        val guard = mutableSetOf<String>()
        while (cursor != null && guard.add(cursor.id)) {
            list.add(cursor)
            cursor = cursor.parentFolderId?.let { folderMap[it] }
        }
        list.reversed()
    }

    val childFolders = remember(folders, activeFolderId) {
        folders.filter { it.parentFolderId == activeFolderId }
    }
    val folderDocs = remember(activeDocs, activeFolderId) {
        activeDocs.filter { it.folderId == activeFolderId }
    }
    val duplicateHashes = remember(activeDocs) {
        activeDocs.mapNotNull { it.sha256Hash?.takeIf { h -> h.isNotBlank() } }
            .groupingBy { it }
            .eachCount()
            .filterValues { it > 1 }
            .keys
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var folderToRename by remember { mutableStateOf<Folder?>(null) }
    var folderToDelete by remember { mutableStateOf<Folder?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        // Breadcrumbs + Actions
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (activeFolderId == null) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable { onSelectFolder(null) }
                ) {
                    Text(
                        text = "Root",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (activeFolderId == null) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
            items(breadcrumbs, key = { it.id }) { crumb ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (crumb.id == activeFolderId) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { onSelectFolder(crumb.id) }
                    ) {
                        Text(
                            text = crumb.name,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (crumb.id == activeFolderId) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { showCreateDialog = true },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("create_folder_button")
            ) {
                Icon(Icons.Filled.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (activeFolder == null) "New folder" else "New subfolder")
            }
            Button(
                onClick = { onUploadIntoFolder(activeFolderId) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("upload_into_folder_button")
            ) {
                Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Upload here")
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (childFolders.isEmpty() && folderDocs.isEmpty()) {
                item {
                    EmptyVaultState(
                        title = if (activeFolder == null) "No folders yet" else "This folder is empty",
                        subtitle = "Create nested folders or upload PDFs directly into this location.",
                        actionLabel = "New folder",
                        onAction = { showCreateDialog = true }
                    )
                }
            }

            if (childFolders.isNotEmpty()) {
                item {
                    Text(
                        text = "Folders (${childFolders.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(childFolders, key = { it.id }) { folder ->
                    val docCount = activeDocs.count { it.folderId == folder.id }
                    val subCount = folders.count { it.parentFolderId == folder.id }
                    var menuOpen by remember { mutableStateOf(false) }

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectFolder(folder.id) }
                            .testTag("folder_card_${folder.id}"),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.Folder,
                                contentDescription = null,
                                tint = parseHexColor(folder.colorHex, MaterialTheme.colorScheme.primary),
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = folder.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = FormatUtils.pluralize(docCount, "PDF") +
                                        if (subCount > 0) " · ${FormatUtils.pluralize(subCount, "subfolder")}" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Box {
                                IconButton(onClick = { menuOpen = true }) {
                                    Icon(
                                        Icons.Filled.MoreVert,
                                        contentDescription = stringResource(R.string.desc_more_options)
                                    )
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Rename") },
                                        leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                                        onClick = { menuOpen = false; folderToRename = folder }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Delete folder", color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Filled.DeleteOutline,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        },
                                        onClick = { menuOpen = false; folderToDelete = folder }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (folderDocs.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (activeFolder == null) "Unfiled PDFs (${folderDocs.size})" else "PDFs in ${activeFolder.name} (${folderDocs.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(folderDocs, key = { it.id }) { doc ->
                    DocumentListCard(
                        doc = doc,
                        folderName = null,
                        isDuplicate = !doc.sha256Hash.isNullOrBlank() && doc.sha256Hash in duplicateHashes,
                        isCachedLocally = !doc.localFilePath.isNullOrBlank() && doc.localFilePath in cachedLocalFiles,
                        pdfStorageManager = pdfStorageManager,
                        onOpen = { onOpenDocument(doc) },
                        onToggleStar = { onToggleStar(doc) },
                        onAskAi = { onAskAi(doc) },
                        onRename = { onRenameDoc(doc) },
                        onMove = { onMoveDoc(doc) },
                        onEditMetadata = { onEditMetadata(doc) },
                        onShare = { onShareDoc(doc) },
                        onExport = { onExportDoc(doc) },
                        onInfo = { onInfoDoc(doc) },
                        onTrash = { onTrashDoc(doc) },
                        onPermanentDelete = { onPermanentDeleteDoc(doc) },
                        onSyncToCloud = { onSyncToCloudDoc(doc) }
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateFolderDialog(
            parentName = activeFolder?.name,
            onDismiss = { showCreateDialog = false },
            onCreate = { name, color ->
                showCreateDialog = false
                onCreateFolder(name, activeFolderId, color)
            }
        )
    }

    folderToRename?.let { folder ->
        RenameDialog(
            title = "Rename folder",
            initialValue = folder.name,
            onDismiss = { folderToRename = null },
            onConfirm = { newName ->
                folderToRename = null
                onRenameFolder(folder.id, newName)
            }
        )
    }

    folderToDelete?.let { folder ->
        val containedCount = activeDocs.count { it.folderId == folder.id }
        AlertDialog(
            onDismissRequest = { folderToDelete = null },
            title = { Text("Delete '${folder.name}'?") },
            text = {
                Text(
                    if (containedCount == 0) {
                        "This folder has no PDFs. Any subfolders will be moved to Root."
                    } else {
                        "This folder contains ${FormatUtils.pluralize(containedCount, "PDF")}. Choose whether to move them safely to Root or send them to Trash."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        folderToDelete = null
                        onDeleteFolder(folder, false)
                    }
                ) {
                    Text(if (containedCount == 0) "Delete folder" else "Move files to Root")
                }
            },
            dismissButton = {
                Row {
                    if (containedCount > 0) {
                        TextButton(
                            onClick = {
                                folderToDelete = null
                                onDeleteFolder(folder, true)
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text("Trash files")
                        }
                    }
                    TextButton(onClick = { folderToDelete = null }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateFolderDialog(
    parentName: String?,
    onDismiss: () -> Unit,
    onCreate: (name: String, colorHex: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedColor by remember { mutableStateOf(FormatUtils.folderPalette.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (parentName == null) "Create folder" else "New subfolder in $parentName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 80) name = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("folder_name_input")
                )
                Text("Color accent", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FormatUtils.folderPalette.forEach { hex ->
                        val isSelected = selectedColor == hex
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(parseHexColor(hex, MaterialTheme.colorScheme.primary))
                                .clickable { selectedColor = hex },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surface)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name.trim(), selectedColor) },
                enabled = name.trim().isNotEmpty(),
                modifier = Modifier.testTag("folder_create_confirm_button")
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
