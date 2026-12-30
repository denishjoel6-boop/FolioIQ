package com.example

import com.example.core.FormatUtils
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class FormatUtilsTest {

    @Test
    fun formatFileSize_coversAllUnitsAndClampsNegative() {
        assertEquals("0 B", FormatUtils.formatFileSize(0L))
        assertEquals("0 B", FormatUtils.formatFileSize(-512L))
        assertEquals("512 B", FormatUtils.formatFileSize(512L))
        assertEquals("1.0 KB", FormatUtils.formatFileSize(1024L))
        assertEquals("1.0 MB", FormatUtils.formatFileSize(1024L * 1024L))
        assertEquals("15.0 GB", FormatUtils.formatFileSize(15L * 1024L * 1024L * 1024L))
        assertEquals("1.0 TB", FormatUtils.formatFileSize(1024L * 1024L * 1024L * 1024L))
    }

    @Test
    fun sanitizePdfFilename_removesUnsafeCharsAndAppendsExtension() {
        assertEquals("Document.pdf", FormatUtils.sanitizePdfFilename("   "))
        assertEquals("My_Report_2026_.pdf", FormatUtils.sanitizePdfFilename("My/Report:2026?"))
        assertEquals("paper.PDF", FormatUtils.sanitizePdfFilename("paper.PDF"))
        val veryLong = "a".repeat(250)
        val sanitized = FormatUtils.sanitizePdfFilename(veryLong)
        assertTrue(sanitized.endsWith(".pdf"))
        assertTrue(sanitized.length <= 179)
    }

    @Test
    fun pluralize_handlesSingularPluralAndCustom() {
        assertEquals("0 PDFs", FormatUtils.pluralize(0, "PDF"))
        assertEquals("1 PDF", FormatUtils.pluralize(1, "PDF"))
        assertEquals("3 PDFs", FormatUtils.pluralize(3, "PDF"))
        assertEquals("1 cloud copy", FormatUtils.pluralize(1, "cloud copy", "cloud copies"))
        assertEquals("2 cloud copies", FormatUtils.pluralize(2, "cloud copy", "cloud copies"))
    }

    @Test
    fun sha256Hex_matchesKnownVector() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            FormatUtils.sha256Hex("")
        )
    }

    @Test
    fun generateShareToken_producesUniqueHashedTokens() {
        val (raw1, hash1) = FormatUtils.generateShareToken()
        val (raw2, hash2) = FormatUtils.generateShareToken()

        assertTrue(raw1.startsWith("fiq_"))
        assertEquals(52, raw1.length) // "fiq_" + 48 hex chars (24 bytes)
        assertEquals(64, hash1.length)
        assertEquals(FormatUtils.sha256Hex(raw1), hash1)
        assertNotEquals(raw1, raw2)
        assertNotEquals(hash1, hash2)
    }

    @Test
    fun formatRelative_clampsFutureAndFormatsRanges() {
        val now = System.currentTimeMillis()
        assertEquals("Just now", FormatUtils.formatRelative(null))
        assertEquals("Just now", FormatUtils.formatRelative(Timestamp(Date(now + 120_000L))))
        assertEquals("5m ago", FormatUtils.formatRelative(Timestamp(Date(now - 5L * 60_000L))))
        assertEquals("2h ago", FormatUtils.formatRelative(Timestamp(Date(now - 2L * 3_600_000L))))
        assertEquals("3d ago", FormatUtils.formatRelative(Timestamp(Date(now - 3L * 86_400_000L))))
    }
}
