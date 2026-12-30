package com.example.core

import com.google.firebase.Timestamp
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

object FormatUtils {
    private val dateFormatter = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
    private val dateTimeFormatter = SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.getDefault())

    fun formatFileSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.getDefault(), "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.getDefault(), "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.getDefault(), "%.1f GB", gb)
    }

    fun formatDate(timestamp: Timestamp?): String {
        val date = timestamp?.toDate() ?: return "Just now"
        return dateFormatter.format(date)
    }

    fun formatDateTime(timestamp: Timestamp?): String {
        val date = timestamp?.toDate() ?: return "Just now"
        return dateTimeFormatter.format(date)
    }

    fun formatRelative(timestamp: Timestamp?): String {
        val date = timestamp?.toDate() ?: return "Just now"
        val diffMs = System.currentTimeMillis() - date.time
        val minutes = diffMs / 60_000L
        return when {
            minutes < 1 -> "Just now"
            minutes < 60 -> "${minutes}m ago"
            minutes < 1440 -> "${minutes / 60}h ago"
            minutes < 10080 -> "${minutes / 1440}d ago"
            else -> dateFormatter.format(Date(date.time))
        }
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun generateShareToken(): Pair<String, String> {
        val rawToken = "fiq_${UUID.randomUUID().toString().replace("-", "")}"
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
