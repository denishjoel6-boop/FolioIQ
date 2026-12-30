package com.example.core

import com.google.firebase.Timestamp
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FormatUtils {
    private val secureRandom = SecureRandom()

    private val dateFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
    }

    private val dateTimeFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.getDefault())
    }

    fun formatFileSize(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        if (safe < 1024L) return "$safe B"
        val kb = safe / 1024.0
        if (kb < 1024.0) return String.format(Locale.getDefault(), "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.getDefault(), "%.1f MB", mb)
        val gb = mb / 1024.0
        if (gb < 1024.0) return String.format(Locale.getDefault(), "%.1f GB", gb)
        val tb = gb / 1024.0
        return String.format(Locale.getDefault(), "%.1f TB", tb)
    }

    fun formatDate(timestamp: Timestamp?): String {
        val date = timestamp?.toDate() ?: return "Just now"
        return dateFormatter.get()?.format(date) ?: "Just now"
    }

    fun formatDateTime(timestamp: Timestamp?): String {
        val date = timestamp?.toDate() ?: return "Just now"
        return dateTimeFormatter.get()?.format(date) ?: "Just now"
    }

    fun formatRelative(timestamp: Timestamp?): String {
        val date = timestamp?.toDate() ?: return "Just now"
        val diffMs = (System.currentTimeMillis() - date.time).coerceAtLeast(0L)
        val minutes = diffMs / 60_000L
        return when {
            minutes < 1 -> "Just now"
            minutes < 60 -> "${minutes}m ago"
            minutes < 1440 -> "${minutes / 60}h ago"
            minutes < 10080 -> "${minutes / 1440}d ago"
            else -> dateFormatter.get()?.format(Date(date.time)) ?: "Just now"
        }
    }

    fun pluralize(count: Int, singular: String, plural: String = "${singular}s"): String =
        "$count ${if (count == 1) singular else plural}"

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun generateShareToken(): Pair<String, String> {
        val randomBytes = ByteArray(24)
        secureRandom.nextBytes(randomBytes)
        val rawToken = "fiq_${randomBytes.joinToString("") { "%02x".format(it) }}"
        return rawToken to sha256Hex(rawToken)
    }

    fun sanitizePdfFilename(raw: String): String {
        val cleaned = raw.trim().ifEmpty { "Document.pdf" }
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .take(175)
        return if (cleaned.lowercase(Locale.ROOT).endsWith(".pdf")) cleaned else "$cleaned.pdf"
    }

    val defaultCategories = listOf(
        "Academic",
        "Research",
        "Financial",
        "Legal",
        "Professional",
        "Personal",
        "General"
    )

    val folderPalette = listOf(
        "#1554F9",
        "#0D9488",
        "#7C3AED",
        "#D97706",
        "#DC2626",
        "#475569"
    )
}
