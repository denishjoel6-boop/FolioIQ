package com.example.ui.screens

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.core.FormatUtils
import com.example.core.getAppCheckDebugToken
import com.example.data.AiDocumentResult
import com.example.data.AiResultType
import com.example.data.CategorySuggestion
import com.example.data.ChatMessage
import com.example.data.PdfDocument
import com.example.data.UiState
import com.example.ui.AiStreamState
import com.example.ui.components.MetaPill
import com.example.ui.theme.MonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiAssistantScreen(
    doc: PdfDocument,
    summaryState: AiStreamState,
    chatStreamState: AiStreamState,
    categoryState: UiState<CategorySuggestion?>,
    savedResults: List<AiDocumentResult>,
    chatMessages: List<ChatMessage>,
    onBack: () -> Unit,
    onGenerateSummary: (detailed: Boolean) -> Unit,
    onSendQuestion: (String) -> Unit,
    onRetryLastQuestion: () -> Unit = {},
    onClearChat: () -> Unit,
    onRunCategorize: () -> Unit,
    onAcceptCategory: (CategorySuggestion) -> Unit,
    onDismissCategory: () -> Unit,
    canRetryChat: Boolean = false,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var selectedTab by rememberSaveable(doc.id) { mutableIntStateOf(0) }
    var questionInput by rememberSaveable(doc.id) { mutableStateOf("") }
    val chatListState = rememberLazyListState()

    LaunchedEffect(selectedTab, chatMessages.size, chatStreamState) {
        if (selectedTab == 1 && (chatMessages.isNotEmpty() || chatStreamState !is AiStreamState.Idle)) {
            val total = chatListState.layoutInfo.totalItemsCount
            if (total > 0) {
                chatListState.animateScrollToItem(total - 1)
            }
        }
    }

    val suggestedPrompts = remember {
        listOf(
            "What is this document about?",
            "Summarize the key findings",
            "List important terms & definitions",
            "Explain this in simpler language"
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Header
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("ai_back_button")) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.desc_back)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "AI Assistant",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Text(
                            text = doc.filename,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (selectedTab == 1 && chatMessages.isNotEmpty()) {
                        IconButton(onClick = onClearChat) {
                            Icon(
                                Icons.Filled.DeleteOutline,
                                contentDescription = "Clear chat"
                            )
                        }
                    }
                }

                PrimaryTabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("Summary") }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Chat PDF") }
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = { Text("Categorize") }
                    )
                }
            }
        }

        when (selectedTab) {
            // --- Tab 0: Summary ---
            0 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { onGenerateSummary(false) },
                                enabled = summaryState !is AiStreamState.Loading && summaryState !is AiStreamState.Streaming,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("generate_short_summary_button")
                            ) {
                                Text("Short summary")
                            }
                            OutlinedButton(
                                onClick = { onGenerateSummary(true) },
                                enabled = summaryState !is AiStreamState.Loading && summaryState !is AiStreamState.Streaming,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("generate_detailed_summary_button")
                            ) {
                                Text("Detailed")
                            }
                        }
                    }

                    item {
                        when (summaryState) {
                            AiStreamState.Idle -> {}
                            AiStreamState.Loading -> {
                                LoadingCard("Reading PDF with Gemini...")
                            }
                            is AiStreamState.Streaming -> {
                                SummaryCard(
                                    label = summaryState.label,
                                    content = summaryState.text,
                                    footer = "Streaming response..."
                                )
                            }
                            is AiStreamState.Success -> {
                                SummaryCard(
                                    label = "Generated Summary",
                                    content = summaryState.text,
                                    footer = "Model: ${summaryState.modelName} · Cached to workspace"
                                )
                            }
                            is AiStreamState.Error -> {
                                ErrorBanner(summaryState.message)
                            }
                        }
                    }

                    val cachedSummaries = savedResults.filter {
                        val t = AiResultType.fromRaw(it.resultType)
                        t == AiResultType.SUMMARY_SHORT || t == AiResultType.SUMMARY_DETAILED
                    }
                    if (cachedSummaries.isNotEmpty()) {
                        item {
                            Text(
                                "Saved summaries (${cachedSummaries.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        items(cachedSummaries, key = { it.id }) { res ->
                            val isDetailed = res.resultType == AiResultType.SUMMARY_DETAILED.name
                            SummaryCard(
                                label = if (isDetailed) "Detailed Analysis" else "Executive Summary",
                                content = res.content,
                                footer = "${res.modelName} · ${FormatUtils.formatRelative(res.createdAt)}"
                            )
                        }
                    }
                }
            }

            // --- Tab 1: Chat with PDF ---
            1 -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = chatListState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (chatMessages.isEmpty() && chatStreamState is AiStreamState.Idle) {
                            item {
                                Text(
                                    "Ask anything about '${doc.filename}'. Answers are grounded strictly in the PDF with page citations.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(10.dp))
                            }
                        }

                        items(chatMessages, key = { it.id }) { msg ->
                            ChatBubble(
                                isUser = msg.role == "USER",
                                text = msg.text,
                                pageRefs = msg.pageRefs
                            )
                        }

                        item {
                            when (chatStreamState) {
                                AiStreamState.Idle -> {}
                                AiStreamState.Loading -> LoadingCard("Searching PDF for your answer...")
                                is AiStreamState.Streaming -> ChatBubble(
                                    isUser = false,
                                    text = chatStreamState.text,
                                    pageRefs = emptyList()
                                )
                                is AiStreamState.Success -> {}
                                is AiStreamState.Error -> ErrorBanner(
                                    message = chatStreamState.message,
                                    onRetry = if (canRetryChat) onRetryLastQuestion else null
                                )
                            }
                        }
                    }

                    // Suggested prompts strip
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(suggestedPrompts) { prompt ->
                            AssistChip(
                                onClick = { onSendQuestion(prompt) },
                                enabled = chatStreamState !is AiStreamState.Loading && chatStreamState !is AiStreamState.Streaming,
                                label = { Text(prompt, maxLines = 1) }
                            )
                        }
                    }

                    // Input bar
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = questionInput,
                                onValueChange = { questionInput = it },
                                placeholder = { Text("Ask about this PDF...") },
                                maxLines = 3,
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("ai_chat_input")
                            )
                            Spacer(Modifier.width(8.dp))
                            val canSend = questionInput.isNotBlank() &&
                                chatStreamState !is AiStreamState.Loading &&
                                chatStreamState !is AiStreamState.Streaming
                            IconButton(
                                onClick = {
                                    val q = questionInput.trim()
                                    if (q.isNotEmpty()) {
                                        questionInput = ""
                                        onSendQuestion(q)
                                    }
                                },
                                enabled = canSend,
                                modifier = Modifier.testTag("ai_send_button")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Send,
                                    contentDescription = stringResource(R.string.desc_send_message),
                                    tint = if (canSend) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                )
                            }
                        }
                    }
                }
            }

            // --- Tab 2: Intelligent Categorization ---
            2 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Category, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Smart Classification", style = MaterialTheme.typography.titleMedium)
                                }
                                Text(
                                    "Current category: ${doc.category ?: "Unassigned"}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                if (doc.tags.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        doc.tags.forEach { tag ->
                                            MetaPill(
                                                text = "#$tag",
                                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                Button(
                                    onClick = onRunCategorize,
                                    enabled = categoryState !is UiState.Loading,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("run_categorize_button")
                                ) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Analyze & suggest category")
                                }
                            }
                        }
                    }

                    item {
                        when (categoryState) {
                            UiState.Loading -> LoadingCard("Classifying PDF with Gemini...")
                            is UiState.Error -> ErrorBanner(categoryState.message)
                            is UiState.Success -> {
                                val suggestion = categoryState.data
                                if (suggestion != null) {
                                    Card(
                                        shape = RoundedCornerShape(16.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    suggestion.category,
                                                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                                MetaPill(
                                                    text = "${suggestion.confidence} confidence",
                                                    containerColor = MaterialTheme.colorScheme.surface,
                                                    contentColor = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            Text(
                                                suggestion.rationale,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                            if (suggestion.suggestedTags.isNotEmpty()) {
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    suggestion.suggestedTags.forEach { tag ->
                                                        MetaPill(
                                                            text = "#$tag",
                                                            containerColor = MaterialTheme.colorScheme.surface,
                                                            contentColor = MaterialTheme.colorScheme.onSurface
                                                        )
                                                    }
                                                }
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                Button(
                                                    onClick = { onAcceptCategory(suggestion) },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .testTag("accept_category_button")
                                                ) {
                                                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Accept")
                                                }
                                                OutlinedButton(
                                                    onClick = onDismissCategory,
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Dismiss")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(label: String, content: String, footer: String) {
    val context = LocalContext.current
    var copied by remember(content) { mutableStateOf(false) }
    val formatted = remember(content) { formatMarkdownLite(content) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MetaPill(
                    text = label,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
                IconButton(
                    onClick = {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText(label, content))
                        copied = true
                    },
                    modifier = Modifier.testTag("copy_summary_button")
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                        contentDescription = "Copy summary",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(
                text = formatted,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = footer,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatMarkdownLite(raw: String): AnnotatedString = buildAnnotatedString {
    val lines = raw.split('\n')
    lines.forEachIndexed { index, rawLine ->
        val trimmed = rawLine.trimStart()
        when {
            trimmed.startsWith("### ") -> {
                val start = length
                append(trimmed.removePrefix("### ").replace("**", ""))
                addStyle(SpanStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp), start, length)
            }
            trimmed.startsWith("## ") -> {
                val start = length
                append(trimmed.removePrefix("## ").replace("**", ""))
                addStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 16.sp), start, length)
            }
            trimmed.startsWith("# ") -> {
                val start = length
                append(trimmed.removePrefix("# ").replace("**", ""))
                addStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 17.sp), start, length)
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                append("• ")
                appendInlineBold(trimmed.drop(2))
            }
            else -> appendInlineBold(rawLine)
        }
        if (index < lines.lastIndex) append('\n')
    }
}

private fun AnnotatedString.Builder.appendInlineBold(text: String) {
    var cursor = 0
    while (cursor < text.length) {
        val open = text.indexOf("**", cursor)
        if (open < 0) {
            append(text.substring(cursor))
            break
        }
        val close = text.indexOf("**", open + 2)
        if (close < 0) {
            append(text.substring(cursor))
            break
        }
        if (open > cursor) append(text.substring(cursor, open))
        val boldStart = length
        append(text.substring(open + 2, close))
        addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), boldStart, length)
        cursor = close + 2
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatBubble(isUser: Boolean, text: String, pageRefs: List<String>) {
    val display = remember(isUser, text) {
        if (isUser) AnnotatedString(text) else formatMarkdownLite(text)
    }
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Surface(
            color = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            ),
            border = if (isUser) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(0.88f)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = display,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                )
                if (pageRefs.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        pageRefs.forEach { ref ->
                            MetaPill(
                                text = ref,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadingCard(text: String) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(12.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ErrorBanner(message: String, onRetry: (() -> Unit)? = null) {
    val context = LocalContext.current
    val isAppCheckError = BuildConfig.DEBUG && message.contains("app check", ignoreCase = true)
    val debugToken = remember(isAppCheckError, context) {
        if (isAppCheckError) getAppCheckDebugToken(context) else null
    }
    var copied by remember(debugToken) { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            if (onRetry != null) {
                OutlinedButton(
                    onClick = onRetry,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.4f)),
                    modifier = Modifier.testTag("ai_retry_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Retry", color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
            if (isAppCheckError && !debugToken.isNullOrBlank()) {
                Text(
                    text = "Register this device's debug token in Firebase Console → App Check → Apps → Manage debug tokens, wait ~1 min, then retry.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                )
                Text(
                    text = debugToken,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onErrorContainer,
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
                        copied = true
                    },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.4f)),
                    modifier = Modifier.testTag("copy_appcheck_token_button")
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (copied) "Token copied" else "Copy debug token",
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }
    }
}
