package com.example.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.FormatUtils
import com.example.core.PdfStorageManager
import com.example.data.Folder
import com.example.data.PdfDocument
import com.example.data.SortField
import com.example.ui.components.DocumentGridCard
import com.example.ui.components.DocumentListCard
import com.example.ui.components.EmptyVaultState
import com.google.firebase.Timestamp

enum class DocumentsMode(val emptyTitle: String, val emptySubtitle: String) {
    ALL(
        "No PDFs uploaded yet",
        "Tap Upload PDF to import documents with magic-byte validation and instant previews."
    ),
    RECENT(
        "No recently opened files",
        "Documents you preview or analyze will appear here for quick access."
    ),
    STARRED(
        "No starred PDFs yet",
        "Star important reports or study guides to keep them pinned here."
    ),
    TRASH(
        "Trash is empty",
        "Deleted PDFs stay safely in Trash until you restore or permanently remove them."
    )
}

@Composable
fun DocumentsScreen(
    mode: DocumentsMode,
    documents: List<PdfDocument>,
    folders: List<Folder>,
    searchQuery: String,
    selectedCategory: String?,
    sortField: SortField,
    isGridView: Boolean,
    duplicatesOnly: Boolean,
    cachedLocalFiles: Set<String>,
    pdfStorageManager: PdfStorageManager,
    onSearchChange: (String) -> Unit,
    onCategoryChange: (String?) -> Unit,
    onSortChange: (SortField) -> Unit,
    onToggleGrid: () -> Unit,
    onToggleDuplicatesOnly: () -> Unit,
    onUploadClick: () -> Unit,
    onEmptyTrash: () -> Unit,
    onOpenDocument: (PdfDocument) -> Unit,
    onToggleStar: (PdfDocument) -> Unit,
    onAskAi: (PdfDocument) -> Unit,
    onRename: (PdfDocument) -> Unit,
    onMove: (PdfDocument) -> Unit,
    onEditMetadata: (PdfDocument) -> Unit,
    onShare: (PdfDocument) -> Unit,
    onExport: (PdfDocument) -> Unit,
    onInfo: (PdfDocument) -> Unit,
    onTrash: (PdfDocument) -> Unit,
    onRestore: (PdfDocument) -> Unit,
    onPermanentDelete: (PdfDocument) -> Unit,
    onSyncToCloud: (PdfDocument) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var confirmEmptyTrash by remember { mutableStateOf(false) }

    val folderMap = remember(folders) { folders.associateBy { it.id } }
    val activeDocs = remember(documents) { documents.filter { !it.trashed } }
    val duplicateHashes = remember(activeDocs) {
        activeDocs.mapNotNull { it.sha256Hash?.takeIf { h -> h.isNotBlank() } }
            .groupingBy { it }
            .eachCount()
            .filterValues { it > 1 }
            .keys
    }

    val modeBaseCount = remember(documents, mode) {
        when (mode) {
            DocumentsMode.ALL, DocumentsMode.RECENT -> documents.count { !it.trashed }
            DocumentsMode.STARRED -> documents.count { !it.trashed && it.starred }
            DocumentsMode.TRASH -> documents.count { it.trashed }
        }
    }

    val filteredDocs = remember(documents, mode, searchQuery, selectedCategory, sortField, duplicatesOnly, folderMap) {
        val base = when (mode) {
            DocumentsMode.ALL -> documents.filter { !it.trashed }
            DocumentsMode.RECENT -> documents.filter { !it.trashed }
                .sortedByDescending { it.lastOpenedAt ?: it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
            DocumentsMode.STARRED -> documents.filter { !it.trashed && it.starred }
            DocumentsMode.TRASH -> documents.filter { it.trashed }
        }
        val q = searchQuery.trim().lowercase()
        val matched = base.filter { doc ->
            val matchesQuery = if (q.isEmpty()) true else {
                val folderName = doc.folderId?.let { folderMap[it]?.name }.orEmpty().lowercase()
                doc.filename.lowercase().contains(q) ||
                    doc.tags.any { it.lowercase().contains(q) } ||
                    doc.category.orEmpty().lowercase().contains(q) ||
                    doc.description.orEmpty().lowercase().contains(q) ||
                    folderName.contains(q)
            }
            val matchesCat = selectedCategory == null || doc.category == selectedCategory
            val matchesDup = !duplicatesOnly || (!doc.sha256Hash.isNullOrBlank() && doc.sha256Hash in duplicateHashes)
            matchesQuery && matchesCat && matchesDup
        }
        when (sortField) {
            SortField.UPDATED_DESC -> {
                if (mode == DocumentsMode.RECENT) matched
                else matched.sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
            }
            SortField.NAME_ASC -> matched.sortedBy { it.filename.lowercase() }
            SortField.SIZE_DESC -> matched.sortedByDescending { it.fileSizeBytes }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Search + View Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search name, tag, folder...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.desc_search_clear)
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("documents_search_input")
            )
            Spacer(Modifier.width(4.dp))
            Box {
                IconButton(
                    onClick = { sortMenuExpanded = true },
                    modifier = Modifier.testTag("sort_docs_button")
                ) {
                    Icon(Icons.Filled.Sort, contentDescription = stringResource(R.string.desc_sort_docs))
                }
                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false }
                ) {
                    SortField.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
                            onClick = {
                                sortMenuExpanded = false
                                onSortChange(option)
                            }
                        )
                    }
                }
            }
            IconButton(
                onClick = onToggleGrid,
                modifier = Modifier.testTag("toggle_view_button")
            ) {
                Icon(
                    imageVector = if (isGridView) Icons.Filled.ViewAgenda else Icons.Filled.GridView,
                    contentDescription = stringResource(R.string.desc_toggle_view)
                )
            }
        }

        // Filter Chips
        if (mode != DocumentsMode.TRASH) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedCategory == null && !duplicatesOnly,
                        onClick = {
                            onCategoryChange(null)
                            if (duplicatesOnly) onToggleDuplicatesOnly()
                        },
                        label = { Text("All ($modeBaseCount)") }
                    )
                }
                if (duplicateHashes.isNotEmpty()) {
                    item {
                        FilterChip(
                            selected = duplicatesOnly,
                            onClick = onToggleDuplicatesOnly,
                            label = { Text("Duplicates") }
                        )
                    }
                }
                items(FormatUtils.defaultCategories) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { onCategoryChange(if (selectedCategory == cat) null else cat) },
                        label = { Text(cat) }
                    )
                }
            }
        } else if (filteredDocs.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val trashedBytes = filteredDocs.sumOf { it.fileSizeBytes }
                Text(
                    "${FormatUtils.pluralize(filteredDocs.size, "item")} in Trash · ${FormatUtils.formatFileSize(trashedBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(
                    onClick = { confirmEmptyTrash = true },
                    modifier = Modifier.testTag("empty_trash_button")
                ) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Empty Trash", color = MaterialTheme.colorScheme.error)
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        if (filteredDocs.isEmpty()) {
            val isFilteredEmpty = searchQuery.isNotBlank() || selectedCategory != null || duplicatesOnly
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.Center
            ) {
                EmptyVaultState(
                    title = if (isFilteredEmpty) "No matching PDFs" else mode.emptyTitle,
                    subtitle = if (isFilteredEmpty) {
                        "Try clearing your search or category filter."
                    } else {
                        mode.emptySubtitle
                    },
                    actionLabel = if (!isFilteredEmpty && mode == DocumentsMode.ALL) "Upload PDF" else null,
                    onAction = if (!isFilteredEmpty && mode == DocumentsMode.ALL) onUploadClick else null
                )
            }
        } else if (isGridView) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 160.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filteredDocs, key = { it.id }) { doc ->
                    DocumentGridCard(
                        doc = doc,
                        isDuplicate = !doc.sha256Hash.isNullOrBlank() && doc.sha256Hash in duplicateHashes,
                        isCachedLocally = !doc.localFilePath.isNullOrBlank() && doc.localFilePath in cachedLocalFiles,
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
                        onTrash = { onTrash(doc) },
                        onRestore = { onRestore(doc) },
                        onPermanentDelete = { onPermanentDelete(doc) },
                        onSyncToCloud = { onSyncToCloud(doc) }
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filteredDocs, key = { it.id }) { doc ->
                    DocumentListCard(
                        doc = doc,
                        folderName = doc.folderId?.let { folderMap[it]?.name },
                        isDuplicate = !doc.sha256Hash.isNullOrBlank() && doc.sha256Hash in duplicateHashes,
                        isCachedLocally = !doc.localFilePath.isNullOrBlank() && doc.localFilePath in cachedLocalFiles,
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
                        onTrash = { onTrash(doc) },
                        onRestore = { onRestore(doc) },
                        onPermanentDelete = { onPermanentDelete(doc) },
                        onSyncToCloud = { onSyncToCloud(doc) }
                    )
                }
            }
        }
    }

    if (confirmEmptyTrash) {
        AlertDialog(
            onDismissRequest = { confirmEmptyTrash = false },
            title = { Text("Empty Trash?") },
            text = {
                val trashedBytes = filteredDocs.sumOf { it.fileSizeBytes }
                Text("This permanently deletes all ${FormatUtils.pluralize(filteredDocs.size, "PDF")} in Trash (${FormatUtils.formatFileSize(trashedBytes)}), removes their local copies, and deletes synced cloud copies when connected. This cannot be undone.")
            },
            confirmButton = {
                Button(
                    onClick = { confirmEmptyTrash = false; onEmptyTrash() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete all")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmptyTrash = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}
