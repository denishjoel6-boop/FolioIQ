package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.PdfStorageManager
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfStorageManagerTest {

    private lateinit var context: Context
    private lateinit var storageManager: PdfStorageManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        storageManager = PdfStorageManager(context)
        File(context.filesDir, "pdfs").deleteRecursively()
    }

    @Test
    fun getFile_blocksPathTraversalOutsidePdfsDir() {
        assertNull(storageManager.getFile("../../etc/passwd"))
        assertNull(storageManager.getFile("../shared_prefs/app.xml"))
        assertNull(storageManager.getFile("nested/file.pdf"))
        assertNull(storageManager.getFile(null))
        assertNull(storageManager.getFile("   "))
    }

    @Test
    fun commitDownloadedPdf_rejectsNonPdfMagicBytes() = runTest {
        val temp = storageManager.createTempDownloadFile()
        temp.writeBytes("not a pdf file at all".toByteArray())

        val result = storageManager.commitDownloadedPdf(temp, "fake.pdf")
        assertTrue(result.isFailure)
        assertFalse(temp.exists())
        assertTrue(storageManager.listCachedFileNames().isEmpty())
    }

    @Test
    fun commitDownloadedPdf_acceptsValidPdfHeaderListAndDelete() = runTest {
        val temp = storageManager.createTempDownloadFile()
        temp.writeBytes("%PDF-1.4\n% minimal header\n%%EOF\n".toByteArray())

        val result = storageManager.commitDownloadedPdf(temp, "sample.pdf")
        assertTrue(result.isSuccess)
        val savedName = result.getOrThrow()
        assertEquals("sample.pdf", savedName)
        assertNotNull(storageManager.getFile(savedName))
        assertTrue(storageManager.fileExists(savedName))
        assertEquals(setOf(savedName), storageManager.listCachedFileNames())

        storageManager.deleteLocalFile(savedName)
        assertFalse(storageManager.fileExists(savedName))
        assertTrue(storageManager.listCachedFileNames().isEmpty())
    }
}
