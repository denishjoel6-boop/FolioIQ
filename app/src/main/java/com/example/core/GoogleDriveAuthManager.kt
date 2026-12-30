package com.example.core

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationClient
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.tasks.await

sealed interface DriveAuthResult {
    data class Authorized(val accessToken: String) : DriveAuthResult
    data class ResolutionRequired(val pendingIntent: PendingIntent) : DriveAuthResult
    data class Error(val message: String) : DriveAuthResult
}

/**
 * Manages least-privilege Google Drive (drive.file) OAuth access tokens via
 * Google Identity AuthorizationClient. Access tokens are kept strictly in memory
 * and proactively rotated before Google's ~60-minute expiry window.
 */
class GoogleDriveAuthManager(
    context: Context,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {

    private val appContext = context.applicationContext
    private val authClient: AuthorizationClient = Identity.getAuthorizationClient(appContext)
    private val driveFileScope = Scope(DRIVE_FILE_SCOPE)

    @Volatile
    private var cachedToken: String? = null

    @Volatile
    private var tokenIssuedAtMs: Long = 0L

    fun getCachedToken(): String? {
        val token = cachedToken?.takeIf { it.isNotBlank() } ?: return null
        return if (isTokenFresh(tokenIssuedAtMs, clockMs())) token else {
            clearToken()
            null
        }
    }

    fun clearToken() {
        cachedToken = null
        tokenIssuedAtMs = 0L
    }

    private fun storeToken(token: String) {
        cachedToken = token
        tokenIssuedAtMs = clockMs()
    }

    suspend fun authorize(): DriveAuthResult {
        getCachedToken()?.let {
            return DriveAuthResult.Authorized(it)
        }
        return try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(driveFileScope))
                .build()
            val result = authClient.authorize(request).await()
            if (result.hasResolution()) {
                val pi = result.pendingIntent
                if (pi != null) {
                    DriveAuthResult.ResolutionRequired(pi)
                } else {
                    DriveAuthResult.Error("Cloud permission prompt could not be opened.")
                }
            } else {
                val token = result.accessToken
                if (!token.isNullOrBlank()) {
                    storeToken(token)
                    DriveAuthResult.Authorized(token)
                } else {
                    DriveAuthResult.Error("No cloud access token returned.")
                }
            }
        } catch (e: Exception) {
            DriveAuthResult.Error(e.localizedMessage ?: "Cloud authorization failed.")
        }
    }

    fun handleResolutionIntent(intent: Intent?): DriveAuthResult {
        if (intent == null) {
            return DriveAuthResult.Error("Cloud permission was cancelled.")
        }
        return try {
            val result = authClient.getAuthorizationResultFromIntent(intent)
            val token = result.accessToken
            if (!token.isNullOrBlank()) {
                storeToken(token)
                DriveAuthResult.Authorized(token)
            } else {
                DriveAuthResult.Error("Cloud permission was not granted.")
            }
        } catch (e: Exception) {
            DriveAuthResult.Error(e.localizedMessage ?: "Cloud permission failed.")
        }
    }

    companion object {
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
        const val TOKEN_MAX_AGE_MS = 50L * 60L * 1000L // Refresh proactively before 60-min expiry

        internal fun isTokenFresh(issuedAtMs: Long, nowMs: Long): Boolean {
            if (issuedAtMs <= 0L) return false
            val age = nowMs - issuedAtMs
            return age in 0L until TOKEN_MAX_AGE_MS
        }
    }
}
