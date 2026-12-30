package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.PdfStorageManager
import com.example.data.PdfDocument
import com.example.ui.theme.MonoFontFamily

@Composable
fun PdfViewerScreen(
    doc: PdfDocument,
    isCachedLocally: Boolean,
    pdfStorageManager: PdfStorageManager,
    onBack: () -> Unit,
    onAskAi: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit,
    onInfo: () -> Unit,
    onDownloadFromCloud: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var totalPages by remember(doc.id) { mutableIntStateOf(doc.pageCount.toInt().coerceAtLeast(1)) }
    var currentPage by rememberSaveable(doc.id) { mutableIntStateOf(0) }
    var pageBitmap by remember(doc.id) { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember(doc.id) { mutableStateOf(true) }
    var isFullscreen by rememberSaveable { mutableStateOf(false) }
    var showJumpDialog by remember { mutableStateOf(false) }
    var jumpInput by remember { mutableStateOf("") }

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    fun clampOffsets(targetScale: Float, x: Float, y: Float): Pair<Float, Float> {
        if (targetScale <= 1.01f) return 0f to 0f
        val maxX = ((targetScale - 1f) * containerSize.width / 2f).coerceAtLeast(0f)
        val maxY = ((targetScale - 1f) * containerSize.height / 2f).coerceAtLeast(0f)
        return x.coerceIn(-maxX, maxX) to y.coerceIn(-maxY, maxY)
    }

    val fileExists = isCachedLocally

    LaunchedEffect(doc.localFilePath, isCachedLocally) {
        if (isCachedLocally) {
            pdfStorageManager.getFile(doc.localFilePath)?.let { file ->
                val count = pdfStorageManager.readPageCount(file)
                if (count > 0) totalPages = count
            }
        }
    }

    LaunchedEffect(doc.localFilePath, currentPage, isCachedLocally) {
        if (!isCachedLocally) {
            pageBitmap = null
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        pageBitmap = pdfStorageManager.renderPage(doc.localFilePath, currentPage, targetWidthPx = 1440)
        scale = 1f
        offsetX = 0f
        offsetY = 0f
        isLoading = false
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF141821))
    ) {
        // Rendered PDF page canvas with pinch-to-zoom & pan
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = if (isFullscreen) 0.dp else 64.dp,
                    bottom = if (isFullscreen) 0.dp else 74.dp
                )
                .clipToBounds()
                .onSizeChanged { containerSize = it }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.2f) {
                                scale = 1f
                                offsetX = 0f
                                offsetY = 0f
                            } else {
                                scale = 2.5f
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newScale = (scale * zoom).coerceIn(1f, 4f)
                        scale = newScale
                        val (cx, cy) = clampOffsets(newScale, offsetX + pan.x, offsetY + pan.y)
                        offsetX = cx
                        offsetY = cy
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val activeBitmap = pageBitmap
            when {
                !fileExists -> {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                if (!doc.driveFileId.isNullOrBlank()) "Available in cloud" else "Local PDF not found",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                if (!doc.driveFileId.isNullOrBlank()) {
                                    "This PDF is backed up safely in your cloud storage. Download it to this device to read, share, or analyze with AI."
                                } else {
                                    "This document's metadata is synced, but the PDF file is only on the device where it was originally uploaded."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            if (!doc.driveFileId.isNullOrBlank()) {
                                Spacer(Modifier.height(16.dp))
                                Button(
                                    onClick = onDownloadFromCloud,
                                    modifier = Modifier.testTag("viewer_download_cloud_button")
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Download PDF")
                                }
                            }
                        }
                    }
                }
                isLoading -> {
                    CircularProgressIndicator(color = Color.White)
                }
                activeBitmap != null && !activeBitmap.isRecycled -> {
                    Image(
                        bitmap = activeBitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.desc_pdf_page),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                                translationY = offsetY
                            )
                    )
                }
                else -> {
                    Text(
                        "Unable to render page ${currentPage + 1}.",
                        color = Color.White.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        // Top Bar
        if (!isFullscreen) {
            Surface(
                color = Color(0xFF0F131B).copy(alpha = 0.94f),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("viewer_back_button")) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.desc_back),
                            tint = Color.White
                        )
                    }
                    Text(
                        text = doc.filename,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onInfo) {
                        Icon(Icons.Filled.Info, contentDescription = stringResource(R.string.desc_doc_info), tint = Color.White)
                    }
                    IconButton(onClick = onShare) {
                        Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.action_share), tint = Color.White)
                    }
                    IconButton(onClick = onExport) {
                        Icon(Icons.Filled.Download, contentDescription = stringResource(R.string.action_export), tint = Color.White)
                    }
                }
            }
        }

        // Floating Ask AI CTA
        if (!isFullscreen && fileExists) {
            ExtendedFloatingActionButton(
                onClick = onAskAi,
                icon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null) },
                text = { Text(stringResource(R.string.action_ask_ai)) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = 84.dp)
                    .testTag("viewer_ask_ai_button")
            )
        }

        // Bottom Viewer Controls
        Surface(
            color = Color(0xFF0F131B).copy(alpha = if (isFullscreen) 0.72f else 0.94f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Page nav
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { if (currentPage > 0) currentPage-- },
                        enabled = currentPage > 0,
                        modifier = Modifier.testTag("viewer_prev_page")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.desc_prev_page),
                            tint = if (currentPage > 0) Color.White else Color.Gray
                        )
                    }
                    Text(
                        text = "${currentPage + 1} / $totalPages",
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                        color = Color.White,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable(enabled = totalPages > 1) {
                                jumpInput = (currentPage + 1).toString()
                                showJumpDialog = true
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("viewer_page_indicator")
                    )
                    IconButton(
                        onClick = { if (currentPage < totalPages - 1) currentPage++ },
                        enabled = currentPage < totalPages - 1,
                        modifier = Modifier.testTag("viewer_next_page")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.desc_next_page),
                            tint = if (currentPage < totalPages - 1) Color.White else Color.Gray
                        )
                    }
                }

                // Zoom + Fullscreen
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        val next = (scale - 0.5f).coerceAtLeast(1f)
                        scale = next
                        val (cx, cy) = clampOffsets(next, offsetX, offsetY)
                        offsetX = cx
                        offsetY = cy
                    }) {
                        Icon(Icons.Filled.ZoomOut, contentDescription = stringResource(R.string.desc_zoom_out), tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = { scale = 1f; offsetX = 0f; offsetY = 0f }) {
                        Icon(Icons.Filled.FitScreen, contentDescription = stringResource(R.string.desc_fit_width), tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = { scale = (scale + 0.5f).coerceAtMost(4f) }) {
                        Icon(Icons.Filled.ZoomIn, contentDescription = stringResource(R.string.desc_zoom_in), tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(2.dp))
                    IconButton(onClick = { isFullscreen = !isFullscreen }) {
                        Icon(
                            imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                            contentDescription = stringResource(R.string.desc_fullscreen),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }

    if (showJumpDialog) {
        val parsed = jumpInput.toIntOrNull()
        val isValid = parsed != null && parsed in 1..totalPages
        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
            title = { Text("Jump to page") },
            text = {
                OutlinedTextField(
                    value = jumpInput,
                    onValueChange = { jumpInput = it.filter { ch -> ch.isDigit() }.take(5) },
                    label = { Text("Page (1–$totalPages)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        parsed?.let { currentPage = (it - 1).coerceIn(0, totalPages - 1) }
                        showJumpDialog = false
                    },
                    enabled = isValid
                ) {
                    Text("Go")
                }
            },
            dismissButton = {
                TextButton(onClick = { showJumpDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
