package com.example.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.core.GoogleDriveAuthManager
import com.example.core.PdfStorageManager
import com.example.core.performSignOut
import com.example.data.AiDocumentRepository
import com.example.data.AppDestination
import com.example.data.FolioRepository
import com.example.data.GoogleDriveSyncRepository
import com.example.data.PdfDocument
import com.example.data.ThemeMode
import com.example.data.ThemePreferences
import com.example.data.UiState
import com.example.ui.components.CloudDownloadDialog
import com.example.ui.components.ConfirmPermanentDeleteDialog
import com.example.ui.components.CreateShareDialog
import com.example.ui.components.CreatedShareResultDialog
import com.example.ui.components.DocumentInfoDialog
import com.example.ui.components.EditMetadataDialog
import com.example.ui.components.MoveToFolderDialog
import com.example.ui.components.RenameDialog
import com.example.ui.components.UploadProgressBanner
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.CreateFolderDialog
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DocumentsMode
import com.example.ui.screens.DocumentsScreen
import com.example.ui.screens.FoldersScreen
import com.example.ui.screens.PdfViewerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SharedScreen
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolioApp(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String,
    userPhotoUrl: String?,
    themeMode: ThemeMode,
    onSignOutComplete: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val vm: FolioViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val pdfManager = PdfStorageManager(app)
                val driveAuth = GoogleDriveAuthManager(app)
                val driveSync = GoogleDriveSyncRepository(pdfManager)
                FolioViewModel(
                    repository = FolioRepository(db),
                    aiRepository = AiDocumentRepository(pdfManager),
                    pdfStorageManager = pdfManager,
                    driveAuthManager = driveAuth,
                    driveSyncRepository = driveSync,
                    themePreferences = ThemePreferences(app),
                    currentUserId = currentUserId,
                    userDisplayName = userDisplayName,
                    userEmail = userEmail,
                    userPhotoUrl = userPhotoUrl
                )
            }
        }
    )

    val destination by vm.destination.collectAsStateWithLifecycle()
    val activeFolderId by vm.activeFolderId.collectAsStateWithLifecycle()
    val viewerDocId by vm.viewerDocId.collectAsStateWithLifecycle()
    val aiDocId by vm.aiDocId.collectAsStateWithLifecycle()
    val profileState by vm.profileState.collectAsStateWithLifecycle()
    val foldersState by vm.foldersState.collectAsStateWithLifecycle()
    val documentsState by vm.documentsState.collectAsStateWithLifecycle()
    val sharesState by vm.sharesState.collectAsStateWithLifecycle()
    val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by vm.selectedCategory.collectAsStateWithLifecycle()
    val sortField by vm.sortField.collectAsStateWithLifecycle()
    val isGridView by vm.isGridView.collectAsStateWithLifecycle()
    val duplicatesOnly by vm.duplicatesOnly.collectAsStateWithLifecycle()
    val uploadProgress by vm.uploadProgress.collectAsStateWithLifecycle()
    val summaryState by vm.summaryState.collectAsStateWithLifecycle()
    val chatStreamState by vm.chatStreamState.collectAsStateWithLifecycle()
    val categoryState by vm.categoryState.collectAsStateWithLifecycle()
    val aiResultsState by vm.activeAiResults.collectAsStateWithLifecycle()
    val chatMessagesState by vm.activeChatMessages.collectAsStateWithLifecycle()
    val createdShare by vm.createdShare.collectAsStateWithLifecycle()
    val cloudConnectionState by vm.cloudConnectionState.collectAsStateWithLifecycle()
    val cloudDownloadProgress by vm.cloudDownloadProgress.collectAsStateWithLifecycle()
    val isBulkSyncing by vm.isBulkSyncing.collectAsStateWithLifecycle()

    val driveAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        vm.onDriveResolutionResult(result.data)
    }
    LaunchedEffect(vm) {
        vm.pendingDriveResolution.collect { pendingIntent ->
            try {
                driveAuthLauncher.launch(IntentSenderRequest.Builder(pendingIntent).build())
            } catch (_: Exception) {
                vm.onDriveResolutionResult(null)
            }
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(vm) {
        vm.snackbars.collect { msg ->
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = msg.text,
                actionLabel = msg.actionLabel,
                duration = if (msg.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                msg.onAction?.invoke()
            }
        }
    }

    val profile = (profileState as? UiState.Success)?.data
    val folders = (foldersState as? UiState.Success)?.data.orEmpty()
    val documents = (documentsState as? UiState.Success)?.data.orEmpty()
    val shares = (sharesState as? UiState.Success)?.data.orEmpty()
    val aiResults = (aiResultsState as? UiState.Success)?.data.orEmpty()
    val chatMessages = (chatMessagesState as? UiState.Success)?.data.orEmpty()

    // Upload target folder tracking (survives Activity recreation while SAF picker is open)
    var uploadTargetFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val folderId = uploadTargetFolderId
        uploadTargetFolderId = null
        if (uris.isNotEmpty()) {
            vm.uploadPdfs(uris, folderId)
        }
    }

    // Export launcher (stores docId via rememberSaveable so Activity recreation never drops export target)
    var docToExportId by rememberSaveable { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val exportId = docToExportId
        docToExportId = null
        val target = exportId?.let { id -> documents.firstOrNull { it.id == id } }
        if (uri != null && target != null) {
            vm.exportPdf(target, uri)
        }
    }

    // Modal Dialogs state
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var docToRename by remember { mutableStateOf<PdfDocument?>(null) }
    var docToMove by remember { mutableStateOf<PdfDocument?>(null) }
    var docToEditMeta by remember { mutableStateOf<PdfDocument?>(null) }
    var docToInfo by remember { mutableStateOf<PdfDocument?>(null) }
    var docToShare by remember { mutableStateOf<PdfDocument?>(null) }
    var docToPermanentDelete by remember { mutableStateOf<PdfDocument?>(null) }

    val triggerUpload: (String?) -> Unit = { folderId ->
        uploadTargetFolderId = folderId
        pdfPickerLauncher.launch(arrayOf("application/pdf"))
    }
    val triggerExport: (PdfDocument) -> Unit = { doc ->
        docToExportId = doc.id
        exportLauncher.launch(doc.filename)
    }
    val triggerSystemShare: (PdfDocument) -> Unit = { doc ->
        val intent = vm.pdfStorageManager.createShareIntent(doc.localFilePath, doc.filename)
        if (intent != null) {
            try {
                context.startActivity(Intent.createChooser(intent, "Share ${doc.filename}"))
            } catch (_: ActivityNotFoundException) {
                scope.launch { snackbarHostState.showSnackbar("No app available to share this PDF.") }
            }
        } else {
            scope.launch { snackbarHostState.showSnackbar("PDF file is not available on this device.") }
        }
    }
    val copyToClipboard: (String) -> Unit = { text ->
        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cb?.setPrimaryClip(ClipData.newPlainText("FolioIQ Share Link", text))
        scope.launch { snackbarHostState.showSnackbar("Link copied to clipboard") }
    }

    // Full-screen secondary routes: AI Assistant & PDF Viewer
    val activeAiDoc = aiDocId?.let { id -> documents.firstOrNull { it.id == id } }
    if (activeAiDoc != null) {
        Box(modifier = Modifier.fillMaxSize()) {
            AiAssistantScreen(
                doc = activeAiDoc,
                summaryState = summaryState,
                chatStreamState = chatStreamState,
                categoryState = categoryState,
                savedResults = aiResults,
                chatMessages = chatMessages,
                onBack = { vm.closeAiAssistant() },
                onGenerateSummary = { detailed -> vm.generateSummary(activeAiDoc, detailed) },
                onSendQuestion = { q -> vm.sendChatQuestion(activeAiDoc, q) },
                onClearChat = { vm.clearChat(activeAiDoc) },
                onRunCategorize = { vm.runCategorization(activeAiDoc) },
                onAcceptCategory = { vm.acceptSuggestedCategory(activeAiDoc, it) },
                onDismissCategory = { vm.dismissSuggestedCategory() }
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(bottom = 68.dp)
            )
        }
        return
    }

    val activeViewerDoc = viewerDocId?.let { id -> documents.firstOrNull { it.id == id } }
    if (activeViewerDoc != null) {
        Box(modifier = Modifier.fillMaxSize()) {
            PdfViewerScreen(
                doc = activeViewerDoc,
                pdfStorageManager = vm.pdfStorageManager,
                onBack = { vm.closePdfViewer() },
                onAskAi = { vm.openAiAssistant(activeViewerDoc) },
                onExport = { triggerExport(activeViewerDoc) },
                onShare = { docToShare = activeViewerDoc },
                onInfo = { docToInfo = activeViewerDoc }
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 68.dp)
            )
        }
        docToInfo?.let { doc ->
            DocumentInfoDialog(
                doc = doc,
                folderName = doc.folderId?.let { fid -> folders.firstOrNull { it.id == fid }?.name },
                localExists = vm.pdfStorageManager.fileExists(doc.localFilePath),
                onDismiss = { docToInfo = null }
            )
        }
        docToShare?.let { doc ->
            CreateShareDialog(
                doc = doc,
                onDismiss = { docToShare = null },
                onCreate = { email, perm, days ->
                    docToShare = null
                    vm.createShareLink(doc, email, perm, days)
                },
                onSystemSharePdf = {
                    docToShare = null
                    triggerSystemShare(doc)
                }
            )
        }
        createdShare?.let { state ->
            CreatedShareResultDialog(
                state = state,
                onCopy = copyToClipboard,
                onDismiss = { vm.dismissCreatedShare() }
            )
        }
        return
    }

    // Back from non-Dashboard tabs returns to Dashboard (still lets FoldersScreen pop subfolders first)
    BackHandler(enabled = destination != AppDestination.DASHBOARD && (destination != AppDestination.FOLDERS || activeFolderId == null)) {
        vm.navigateTo(AppDestination.DASHBOARD)
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)

    val drawerContent: @Composable () -> Unit = {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.PictureAsPdf,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
            Button(
                onClick = {
                    scope.launch { drawerState.close() }
                    triggerUpload(if (destination == AppDestination.FOLDERS) activeFolderId else null)
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 4.dp)
                    .testTag("drawer_upload_button")
            ) {
                Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_upload_pdf))
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(Modifier.height(8.dp))
            AppDestination.entries.forEach { dest ->
                val countBadge = when (dest) {
                    AppDestination.MY_DOCUMENTS -> documents.count { !it.trashed }.takeIf { it > 0 }?.toString()
                    AppDestination.STARRED -> documents.count { !it.trashed && it.starred }.takeIf { it > 0 }?.toString()
                    AppDestination.TRASH -> documents.count { it.trashed }.takeIf { it > 0 }?.toString()
                    else -> null
                }
                NavigationDrawerItem(
                    label = { Text(dest.label) },
                    selected = destination == dest,
                    onClick = {
                        vm.navigateTo(dest)
                        scope.launch { drawerState.close() }
                    },
                    icon = { Icon(destinationIcon(dest, destination == dest), contentDescription = null) },
                    badge = countBadge?.let { { Text(it, style = MaterialTheme.typography.labelSmall) } },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
            }
        }
    }

    val mainScaffold: @Composable (showMenuButton: Boolean, showBottomBar: Boolean) -> Unit = { showMenu, showBottomBar ->
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = destination.label,
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    navigationIcon = {
                        if (showMenu) {
                            IconButton(
                                onClick = { scope.launch { drawerState.open() } },
                                modifier = Modifier.testTag("open_drawer_button")
                            ) {
                                Icon(Icons.Filled.Menu, contentDescription = stringResource(R.string.desc_app_menu))
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            floatingActionButton = {
                if (destination != AppDestination.SETTINGS && destination != AppDestination.TRASH && destination != AppDestination.SHARED) {
                    ExtendedFloatingActionButton(
                        onClick = { triggerUpload(if (destination == AppDestination.FOLDERS) activeFolderId else null) },
                        icon = { Icon(Icons.Filled.UploadFile, contentDescription = null) },
                        text = { Text("Upload PDF") },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("fab_upload_pdf")
                    )
                }
            },
            bottomBar = {
                if (showBottomBar) {
                    val primaryTabs = listOf(
                        AppDestination.DASHBOARD to "Home",
                        AppDestination.MY_DOCUMENTS to "Files",
                        AppDestination.FOLDERS to "Folders",
                        AppDestination.SHARED to "Shared",
                        AppDestination.SETTINGS to "Settings"
                    )
                    NavigationBar {
                        primaryTabs.forEach { (dest, shortLabel) ->
                            val selected = destination == dest ||
                                (dest == AppDestination.MY_DOCUMENTS &&
                                    (destination == AppDestination.RECENT || destination == AppDestination.STARRED || destination == AppDestination.TRASH))
                            NavigationBarItem(
                                selected = selected,
                                onClick = { vm.navigateTo(dest) },
                                icon = { Icon(destinationIcon(dest, selected), contentDescription = shortLabel) },
                                label = { Text(shortLabel, maxLines = 1) }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                UploadProgressBanner(
                    progress = uploadProgress,
                    onCancel = { vm.cancelUpload() }
                )

                val dataError = (documentsState as? UiState.Error)?.message
                    ?: (foldersState as? UiState.Error)?.message
                if (dataError != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = dataError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (documentsState is UiState.Loading && documents.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    when (destination) {
                        AppDestination.DASHBOARD -> DashboardScreen(
                            profile = profile,
                            documents = documents,
                            folders = folders,
                            shares = shares,
                            pdfStorageManager = vm.pdfStorageManager,
                            onUploadClick = { triggerUpload(null) },
                            onCreateFolderClick = { showCreateFolderDialog = true },
                            onSearchClick = { vm.navigateTo(AppDestination.MY_DOCUMENTS) },
                            onOpenDocument = { vm.openPdfViewer(it) },
                            onOpenFolder = { vm.openFolder(it) },
                            onNavigate = { vm.navigateTo(it) },
                            onToggleStar = { vm.toggleStar(it) },
                            onAskAi = { vm.openAiAssistant(it) },
                            onRename = { docToRename = it },
                            onMove = { docToMove = it },
                            onEditMetadata = { docToEditMeta = it },
                            onShare = { docToShare = it },
                            onExport = triggerExport,
                            onInfo = { docToInfo = it },
                            onTrash = { vm.moveToTrash(it) },
                            onPermanentDelete = { docToPermanentDelete = it },
                            onSyncToCloud = { vm.syncDocumentToCloud(it) }
                        )

                        AppDestination.MY_DOCUMENTS,
                        AppDestination.RECENT,
                        AppDestination.STARRED,
                        AppDestination.TRASH -> {
                            val mode = when (destination) {
                                AppDestination.RECENT -> DocumentsMode.RECENT
                                AppDestination.STARRED -> DocumentsMode.STARRED
                                AppDestination.TRASH -> DocumentsMode.TRASH
                                else -> DocumentsMode.ALL
                            }
                            DocumentsScreen(
                                mode = mode,
                                documents = documents,
                                folders = folders,
                                searchQuery = searchQuery,
                                selectedCategory = selectedCategory,
                                sortField = sortField,
                                isGridView = isGridView,
                                duplicatesOnly = duplicatesOnly,
                                pdfStorageManager = vm.pdfStorageManager,
                                onSearchChange = { vm.setSearchQuery(it) },
                                onCategoryChange = { vm.setSelectedCategory(it) },
                                onSortChange = { vm.setSortField(it) },
                                onToggleGrid = { vm.toggleGridView() },
                                onToggleDuplicatesOnly = { vm.toggleDuplicatesOnly() },
                                onUploadClick = { triggerUpload(null) },
                                onEmptyTrash = { vm.emptyTrash() },
                                onOpenDocument = { vm.openPdfViewer(it) },
                                onToggleStar = { vm.toggleStar(it) },
                                onAskAi = { vm.openAiAssistant(it) },
                                onRename = { docToRename = it },
                                onMove = { docToMove = it },
                                onEditMetadata = { docToEditMeta = it },
                                onShare = { docToShare = it },
                                onExport = triggerExport,
                                onInfo = { docToInfo = it },
                                onTrash = { vm.moveToTrash(it) },
                                onRestore = { vm.restoreFromTrash(it) },
                                onPermanentDelete = { docToPermanentDelete = it },
                                onSyncToCloud = { vm.syncDocumentToCloud(it) }
                            )
                        }

                        AppDestination.FOLDERS -> FoldersScreen(
                            folders = folders,
                            documents = documents,
                            activeFolderId = activeFolderId,
                            pdfStorageManager = vm.pdfStorageManager,
                            onSelectFolder = { vm.openFolder(it) },
                            onCreateFolder = { name, parentId, color -> vm.createFolder(name, parentId, color) },
                            onRenameFolder = { id, newName -> vm.renameFolder(id, newName) },
                            onDeleteFolder = { folder, toTrash -> vm.deleteFolder(folder, toTrash) },
                            onUploadIntoFolder = { fid -> triggerUpload(fid) },
                            onOpenDocument = { vm.openPdfViewer(it) },
                            onToggleStar = { vm.toggleStar(it) },
                            onAskAi = { vm.openAiAssistant(it) },
                            onRenameDoc = { docToRename = it },
                            onMoveDoc = { docToMove = it },
                            onEditMetadata = { docToEditMeta = it },
                            onShareDoc = { docToShare = it },
                            onExportDoc = triggerExport,
                            onInfoDoc = { docToInfo = it },
                            onTrashDoc = { vm.moveToTrash(it) },
                            onPermanentDeleteDoc = { docToPermanentDelete = it },
                            onSyncToCloudDoc = { vm.syncDocumentToCloud(it) }
                        )

                        AppDestination.SHARED -> SharedScreen(
                            shares = shares,
                            onRevoke = { vm.revokeShare(it) },
                            onDelete = { vm.deleteShare(it) },
                            onGoToDocuments = { vm.navigateTo(AppDestination.MY_DOCUMENTS) }
                        )

                        AppDestination.SETTINGS -> SettingsScreen(
                            profile = profile,
                            documents = documents,
                            themeMode = themeMode,
                            onThemeChange = { vm.setThemeMode(it) },
                            onMaxUploadChange = { vm.setMaxUploadMb(it) },
                            onSignOut = {
                                vm.clearCloudSession()
                                performSignOut(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onSignOutComplete = onSignOutComplete
                                )
                            },
                            onOpenTrash = { vm.navigateTo(AppDestination.TRASH) },
                            pdfStorageManager = vm.pdfStorageManager,
                            cloudConnectionState = cloudConnectionState,
                            isBulkSyncing = isBulkSyncing,
                            onConnectCloudSync = { vm.connectCloudSync() },
                            onSyncPending = { vm.syncAllPendingToCloud() },
                            onFreeLocalCache = { vm.freeLocalCache() }
                        )
                    }
                }
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 840.dp
        if (isExpanded) {
            PermanentNavigationDrawer(
                drawerContent = {
                    PermanentDrawerSheet(modifier = Modifier.width(264.dp)) {
                        drawerContent()
                    }
                }
            ) {
                mainScaffold(false, false)
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(modifier = Modifier.width(280.dp)) {
                        drawerContent()
                    }
                }
            ) {
                mainScaffold(true, true)
            }
        }
    }

    // Dialog overlays
    if (showCreateFolderDialog) {
        CreateFolderDialog(
            parentName = null,
            onDismiss = { showCreateFolderDialog = false },
            onCreate = { name, color ->
                showCreateFolderDialog = false
                vm.createFolder(name, null, color)
            }
        )
    }
    docToRename?.let { doc ->
        RenameDialog(
            title = "Rename PDF",
            initialValue = doc.filename,
            onDismiss = { docToRename = null },
            onConfirm = { newName ->
                docToRename = null
                vm.renameDocument(doc, newName)
            }
        )
    }
    docToMove?.let { doc ->
        MoveToFolderDialog(
            doc = doc,
            folders = folders,
            onDismiss = { docToMove = null },
            onSelect = { folderId ->
                docToMove = null
                vm.moveDocument(doc, folderId)
            }
        )
    }
    docToEditMeta?.let { doc ->
        EditMetadataDialog(
            doc = doc,
            onDismiss = { docToEditMeta = null },
            onSave = { desc, tags, cat ->
                docToEditMeta = null
                vm.updateDocumentMetadata(doc, desc, tags, cat)
            }
        )
    }
    docToInfo?.let { doc ->
        DocumentInfoDialog(
            doc = doc,
            folderName = doc.folderId?.let { fid -> folders.firstOrNull { it.id == fid }?.name },
            localExists = vm.pdfStorageManager.fileExists(doc.localFilePath),
            onDismiss = { docToInfo = null }
        )
    }
    docToShare?.let { doc ->
        CreateShareDialog(
            doc = doc,
            onDismiss = { docToShare = null },
            onCreate = { email, perm, days ->
                docToShare = null
                vm.createShareLink(doc, email, perm, days)
            },
            onSystemSharePdf = {
                docToShare = null
                triggerSystemShare(doc)
            }
        )
    }
    createdShare?.let { state ->
        CreatedShareResultDialog(
            state = state,
            onCopy = copyToClipboard,
            onDismiss = { vm.dismissCreatedShare() }
        )
    }
    docToPermanentDelete?.let { doc ->
        ConfirmPermanentDeleteDialog(
            doc = doc,
            onDismiss = { docToPermanentDelete = null },
            onConfirm = {
                docToPermanentDelete = null
                vm.permanentlyDelete(doc)
            }
        )
    }
    if (cloudDownloadProgress.active) {
        CloudDownloadDialog(
            filename = cloudDownloadProgress.filename,
            bytesRead = cloudDownloadProgress.bytesRead,
            totalBytes = cloudDownloadProgress.totalBytes,
            onCancel = { vm.cancelCloudDownload() }
        )
    }
}

private fun destinationIcon(dest: AppDestination, selected: Boolean): ImageVector = when (dest) {
    AppDestination.DASHBOARD -> if (selected) Icons.Filled.Dashboard else Icons.Outlined.Dashboard
    AppDestination.MY_DOCUMENTS -> if (selected) Icons.Filled.Description else Icons.Outlined.Description
    AppDestination.RECENT -> Icons.Filled.History
    AppDestination.STARRED -> Icons.Filled.Star
    AppDestination.SHARED -> if (selected) Icons.Filled.Share else Icons.Outlined.Share
    AppDestination.FOLDERS -> if (selected) Icons.Filled.Folder else Icons.Outlined.Folder
    AppDestination.TRASH -> Icons.Filled.DeleteOutline
    AppDestination.SETTINGS -> if (selected) Icons.Filled.Settings else Icons.Outlined.Settings
}
