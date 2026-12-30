package com.example.data

import android.util.Log
import com.example.core.FormatUtils
import com.example.core.PdfStorageManager
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiDocumentRepository"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 40_000L
private const val FALLBACK_TIMEOUT_MS = 45_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val PAGE_REF_REGEX = Regex("\\b(?:Page|page|p\\.)\\s*(\\d{1,4})\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class CategorySuggestion(
    val category: String,
    val confidence: String,
    val rationale: String,
    val suggestedTags: List<String>,
    val modelName: String
)

data class ChatAnswer(
    val text: String,
    val pageRefs: List<String>,
    val modelName: String
)

class AiDocumentRepository(private val pdfStorageManager: PdfStorageManager) {

    private val systemPrompt = content {
        text(
            "You are FolioIQ's document intelligence assistant. Analyze only the provided PDF document. " +
                "Cite supporting page numbers as [Page N] wherever possible. If a requested fact is not " +
                "present in the document, state clearly that the document does not contain that information " +
                "rather than fabricating details. Keep formatting clean and scannable."
        )
    }

    private fun createGeneralModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = systemPrompt
        )

    private val primaryModel by lazy {
        createGeneralModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createGeneralModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    private val categorySchema = Schema.obj(
        properties = mapOf(
            "category" to Schema.enumeration(
                values = FormatUtils.defaultCategories,
                description = "Best matching category for this document"
            ),
            "confidence" to Schema.enumeration(
                values = listOf("High", "Medium", "Low"),
                description = "Confidence level of the categorization"
            ),
            "rationale" to Schema.string(
                description = "Short 1-2 sentence explanation referencing document content"
            ),
            "suggestedTags" to Schema.array(
                items = Schema.string(),
                description = "3 to 5 concise lowercase tags relevant to the PDF"
            )
        )
    )

    private fun categoryConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = categorySchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryCategoryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = categoryConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackCategoryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = categoryConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private class PartialStreamFailure(cause: Throwable) : Exception(cause.message, cause)

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel, String) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, PRIMARY_MODEL) }
        } catch (e: PartialStreamFailure) {
            throw (e.cause ?: e)
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, FALLBACK_MODEL) }
    }

    private suspend fun buildDocumentContent(
        document: PdfDocument,
        instruction: String
    ): Content {
        val pdfBytes = try {
            pdfStorageManager.readBytesForAi(document.localFilePath)
        } catch (_: OutOfMemoryError) {
            Log.w(TAG, "OOM reading PDF bytes for AI; falling back to sampled pages")
            null
        }
        if (pdfBytes != null) {
            try {
                return content {
                    inlineData(pdfBytes, "application/pdf")
                    text(instruction)
                }
            } catch (_: OutOfMemoryError) {
                Log.w(TAG, "OOM building inline PDF payload; falling back to sampled pages")
            }
        }
        val sampledPages = pdfStorageManager.renderSampledPagesForAi(document.localFilePath, maxPages = 6)
        return if (sampledPages.isNotEmpty()) {
            content {
                text(
                    "The PDF '${document.filename}' (${document.pageCount} pages) is large, so " +
                        "sampled rendered pages are provided below with their page numbers."
                )
                sampledPages.forEach { (pageNum, bitmap) ->
                    text("--- Page $pageNum ---")
                    image(bitmap)
                }
                text(instruction)
            }
        } else {
            throw IllegalStateException(
                "The local PDF file is not available on this device. Re-import or download the PDF to run AI analysis."
            )
        }
    }

    suspend fun streamSummary(
        document: PdfDocument,
        detailed: Boolean,
        onChunk: (String) -> Unit
    ): Result<Pair<String, String>> {
        return try {
            val promptText = if (detailed) {
                """
                Provide a comprehensive, detailed analysis of this PDF using clear section headers:
                ## Document Overview
                ## Main Topics
                ## Important Points
                ## Key Findings & Evidence
                ## Important Terminology
                ## Conclusion
                Include [Page N] references where applicable.
                """.trimIndent()
            } else {
                """
                Provide a concise executive summary of this PDF with:
                ## Overview (2-3 sentences)
                ## Key Takeaways (3-5 bullet points with [Page N] refs)
                ## Conclusion (1 sentence)
                """.trimIndent()
            }

            val payload = buildDocumentContent(document, promptText)
            val result = runWithFallback(primaryModel, fallbackModel) { model, usedModel ->
                val acc = StringBuilder()
                try {
                    model.generateContentStream(payload).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            acc.append(delta)
                            onChunk(acc.toString())
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (acc.isNotEmpty()) throw PartialStreamFailure(e)
                    throw e
                }
                acc.toString() to usedModel
            }

            if (result.first.isBlank()) {
                Result.failure(IllegalStateException("Gemini returned an empty summary."))
            } else {
                Result.success(result)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Summary generation timed out", e)
            Result.failure(Exception("Summary generation timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Summary generation failed", e)
            Result.failure(e)
        }
    }

    suspend fun streamChatAnswer(
        document: PdfDocument,
        priorMessages: List<ChatMessage>,
        question: String,
        onChunk: (String) -> Unit
    ): Result<ChatAnswer> {
        return try {
            val docContext = buildDocumentContent(
                document,
                "Reference PDF attached for Q&A: '${document.filename}' (${document.pageCount} pages). " +
                    "Answer subsequent questions strictly from this PDF and cite [Page N]."
            )

            val history = mutableListOf<Content>()
            history.add(docContext)
            history.add(
                content("model") {
                    text("Understood. I have read '${document.filename}' and will answer using only its content with [Page N] citations.")
                }
            )
            val cleanedPrior = buildList<Pair<String, String>> {
                priorMessages.takeLast(10).forEach { msg ->
                    val role = if (msg.role == "MODEL") "model" else "user"
                    val text = msg.text.trim()
                    if (text.isEmpty()) return@forEach
                    val last = lastOrNull()
                    if (last != null && last.first == role) {
                        set(lastIndex, role to "${last.second}\n\n$text")
                    } else {
                        add(role to text)
                    }
                }
                // History must end with a "model" turn because sendMessageStream appends the new "user" question.
                while (isNotEmpty() && last().first == "user") {
                    removeAt(lastIndex)
                }
            }
            cleanedPrior.forEach { (role, text) ->
                history.add(content(role) { text(text) })
            }

            val answer = runWithFallback(primaryModel, fallbackModel) { model, usedModel ->
                val chat = model.startChat(history = history.toList())
                val acc = StringBuilder()
                try {
                    chat.sendMessageStream(question).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            acc.append(delta)
                            onChunk(acc.toString())
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (acc.isNotEmpty()) throw PartialStreamFailure(e)
                    throw e
                }
                acc.toString() to usedModel
            }

            val fullText = answer.first.trim()
            if (fullText.isBlank()) {
                return Result.failure(IllegalStateException("Gemini returned an empty answer."))
            }
            val pageRefs = PAGE_REF_REGEX.findAll(fullText)
                .map { "Page ${it.groupValues[1]}" }
                .distinct()
                .take(12)
                .toList()

            Result.success(ChatAnswer(text = fullText, pageRefs = pageRefs, modelName = answer.second))
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Chat response timed out", e)
            Result.failure(Exception("Response timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Chat generation failed", e)
            Result.failure(e)
        }
    }

    suspend fun suggestCategory(document: PdfDocument): Result<CategorySuggestion> {
        return try {
            val payload = buildDocumentContent(
                document,
                "Classify this PDF into the single best category, assign confidence, explain briefly, and propose 3-5 concise lowercase tags."
            )
            val (jsonString, usedModel) = runWithFallback(primaryCategoryModel, fallbackCategoryModel) { model, name ->
                val buffer = StringBuilder()
                model.generateContentStream(payload).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString() to name
            }
            if (jsonString.isBlank()) {
                return Result.failure(IllegalStateException("Gemini returned empty categorization data."))
            }
            val json = JSONObject(jsonString)
            val category = json.optString("category", "General")
                .takeIf { it in FormatUtils.defaultCategories } ?: "General"
            val confidence = json.optString("confidence", "Medium")
            val rationale = json.optString("rationale", "Classified based on document content.")
            val tagsArray = json.optJSONArray("suggestedTags")
            val tags = buildList {
                if (tagsArray != null) {
                    for (i in 0 until tagsArray.length()) {
                        val tag = tagsArray.optString(i).trim().lowercase().take(40)
                        if (tag.isNotEmpty()) add(tag)
                    }
                }
            }.distinct().take(5)

            Result.success(
                CategorySuggestion(
                    category = category,
                    confidence = confidence,
                    rationale = rationale,
                    suggestedTags = tags,
                    modelName = usedModel
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Categorization timed out", e)
            Result.failure(Exception("Categorization timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Categorization failed", e)
            Result.failure(e)
        }
    }
}
