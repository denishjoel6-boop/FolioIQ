package com.example

import com.example.core.GoogleDriveAuthManager
import com.example.data.DriveAuthExpiredException
import com.example.data.GoogleDriveSyncRepository
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveSyncLogicTest {

    @Test
    fun isTokenFresh_enforcesExpiryAndClockBounds() {
        val issued = 1_000_000L
        val maxAge = GoogleDriveAuthManager.TOKEN_MAX_AGE_MS

        assertFalse(GoogleDriveAuthManager.isTokenFresh(0L, issued))
        assertFalse(GoogleDriveAuthManager.isTokenFresh(-1L, issued))
        assertTrue(GoogleDriveAuthManager.isTokenFresh(issued, issued))
        assertTrue(GoogleDriveAuthManager.isTokenFresh(issued, issued + maxAge - 1L))
        assertFalse(GoogleDriveAuthManager.isTokenFresh(issued, issued + maxAge))
        assertFalse(GoogleDriveAuthManager.isTokenFresh(issued, issued + maxAge + 10_000L))
        // Clock moved backwards (negative age)
        assertFalse(GoogleDriveAuthManager.isTokenFresh(issued, issued - 1L))
    }

    @Test
    fun mapHttpError_classifiesAuthQuotaPermissionAndRetryableErrors() {
        assertTrue(
            GoogleDriveSyncRepository.mapHttpError(401, "", "upload") is DriveAuthExpiredException
        )

        val apiDisabled = GoogleDriveSyncRepository.mapHttpError(
            403,
            """{"error":{"errors":[{"reason":"accessNotConfigured"}]}}""",
            "upload"
        )
        assertTrue(apiDisabled.message.orEmpty().contains("not enabled", ignoreCase = true))

        val quotaExceeded = GoogleDriveSyncRepository.mapHttpError(
            403,
            """{"error":{"errors":[{"reason":"storageQuotaExceeded"}]}}""",
            "upload"
        )
        assertTrue(quotaExceeded.message.orEmpty().contains("full", ignoreCase = true))

        val generic403 = GoogleDriveSyncRepository.mapHttpError(403, "forbidden", "delete")
        assertTrue(generic403.message.orEmpty().contains("permission denied", ignoreCase = true))

        val http507 = GoogleDriveSyncRepository.mapHttpError(507, "", "upload")
        assertTrue(http507.message.orEmpty().contains("full", ignoreCase = true))

        assertTrue(
            GoogleDriveSyncRepository.mapHttpError(429, "", "upload")
                is GoogleDriveSyncRepository.RetryableDriveException
        )
        assertTrue(
            GoogleDriveSyncRepository.mapHttpError(503, "", "download")
                is GoogleDriveSyncRepository.RetryableDriveException
        )

        val badReq = GoogleDriveSyncRepository.mapHttpError(400, "", "rename")
        assertFalse(badReq is GoogleDriveSyncRepository.RetryableDriveException)
        assertTrue(badReq.message.orEmpty().contains("HTTP 400"))
    }
}
