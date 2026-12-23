package com.example.core.security

import android.accounts.Account
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import java.security.MessageDigest
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.ui.theme.WallpaperThemeExtractor
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "Auth"

object GoogleWorkspaceScopes {
    const val DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"
    const val DRIVE_METADATA_READONLY = "https://www.googleapis.com/auth/drive.metadata.readonly"
    const val DOCUMENTS = "https://www.googleapis.com/auth/documents"
    const val CALENDAR_EVENTS = "https://www.googleapis.com/auth/calendar.events"
    const val GMAIL_READONLY = "https://www.googleapis.com/auth/gmail.readonly"
    const val GMAIL_COMPOSE = "https://www.googleapis.com/auth/gmail.compose"

    val DRIVE_SCOPES = listOf(DRIVE_FILE, DRIVE_METADATA_READONLY)
    val DOCS_SCOPES = listOf(DRIVE_FILE, DOCUMENTS)
    val CALENDAR_SCOPES = listOf(CALENDAR_EVENTS)
    val GMAIL_SCOPES = listOf(GMAIL_READONLY, GMAIL_COMPOSE)

    val ALL_WORKSPACE_SCOPES = listOf(
        DRIVE_FILE,
        DRIVE_METADATA_READONLY,
        DOCUMENTS,
        CALENDAR_EVENTS,
        GMAIL_READONLY,
        GMAIL_COMPOSE
    )

    fun scopesForService(serviceKey: String): List<String> = when (serviceKey.lowercase()) {
        "drive" -> DRIVE_SCOPES
        "docs" -> DOCS_SCOPES
        "calendar" -> CALENDAR_SCOPES
        "gmail" -> GMAIL_SCOPES
        else -> ALL_WORKSPACE_SCOPES
    }
}

sealed interface WorkspaceAuthOutcome {
    data class Authorized(val accessToken: String, val grantedScopes: Set<String>) : WorkspaceAuthOutcome
    data class NeedsConsent(val intentSender: IntentSender) : WorkspaceAuthOutcome
    data class Unavailable(val reason: String) : WorkspaceAuthOutcome
}

data class GoogleAvatarSyncResult(
    val localPath: String,
    val primaryArgb: Long,
    val secondaryArgb: Long
)

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

fun safeCurrentFirebaseUser(context: Context): FirebaseUser? = runCatching {
    if (isFirebaseAvailable(context)) Firebase.auth.currentUser else null
}.getOrNull()

fun safeFirebaseUserFlow(context: Context): Flow<FirebaseUser?> {
    if (!isFirebaseAvailable(context)) return flowOf(null)
    val auth = runCatching { Firebase.auth }.getOrNull() ?: return flowOf(null)
    return auth.authStateFlow()
}

fun isNetworkOnline(context: Context): Boolean {
    val cm = runCatching {
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    }.getOrNull() ?: return false
    return runCatching {
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val notSuspended = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
        } else {
            true
        }
        hasInternet && notSuspended
    }.getOrDefault(false)
}

private tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun resolveDefaultWebClientId(context: Context): String? = runCatching {
    context.getString(R.string.default_web_client_id).takeIf { it.isNotBlank() }
}.getOrNull()

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager?,
    scope: CoroutineScope,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit
) {
    if (!isFirebaseAvailable(context) || credentialManager == null) {
        onUnauthenticated()
        return
    }
    val activity = context.findActivity()
    if (activity == null) {
        onUnauthenticated()
        return
    }
    val auth = runCatching { Firebase.auth }.getOrNull()
    if (auth == null) {
        onUnauthenticated()
        return
    }
    if (auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    if (!isNetworkOnline(context)) {
        onUnauthenticated()
        return
    }
    val clientId = resolveDefaultWebClientId(context)
    if (clientId == null) {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val signedIn = withTimeoutOrNull(12_000L) {
                    auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                }
                if (signedIn != null) onAuthSuccess() else onUnauthenticated()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager?,
    scope: CoroutineScope,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    onAuthCancelled: () -> Unit = {}
) {
    if (!isFirebaseAvailable(context)) {
        onAuthError("Google Cloud Sync is disabled in this build (Firebase config absent). All chats and keys remain saved locally.")
        return
    }
    if (!isNetworkOnline(context)) {
        onAuthError("You appear to be offline. Connect to Wi-Fi or mobile data to sign in with Google.")
        return
    }
    val auth = runCatching { Firebase.auth }.getOrNull()
    if (auth == null || credentialManager == null) {
        onAuthError("Google Sign-In service is unavailable on this device.")
        return
    }
    val clientId = resolveDefaultWebClientId(context)
    if (clientId == null) {
        onAuthError("Google Sign-In configuration missing: default_web_client_id not found.")
        return
    }
    val activity = context.findActivity()
    if (activity == null) {
        onAuthError("Activity context required for interactive Google Sign-In.")
        return
    }

    scope.launch {
        try {
            val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
            val primaryRequest = GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()
            val cred = try {
                credentialManager.getCredential(activity, primaryRequest).credential
            } catch (e: NoCredentialException) {
                // Fallback for devices/Play Services where GetSignInWithGoogleOption yields NoCredentialException
                val fallbackOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(clientId)
                    .setAutoSelectEnabled(false)
                    .build()
                val fallbackRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(fallbackOption)
                    .build()
                credentialManager.getCredential(activity, fallbackRequest).credential
            }
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val signedIn = withTimeoutOrNull(20_000L) {
                    auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                }
                if (signedIn != null) {
                    onAuthSuccess()
                } else {
                    onAuthError("Google Sign-In timed out contacting Firebase Auth. Please check your connection and try again.")
                }
            } else {
                onAuthError("Unexpected credential type returned by Google.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: CancellationException) {
            throw e
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google account available on device: ${e.message}", e)
            onAuthError("No Google account found on this device. Add a Google account in system Settings and try again.")
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In failed", e)
            onAuthError(e.localizedMessage ?: "Google Sign-In failed. Check Google Play Services and network.")
        }
    }
}

fun signOutGoogle(
    credentialManager: CredentialManager?,
    scope: CoroutineScope,
    context: Context? = null,
    clearThirdPartyVaultKeys: Boolean = false,
    onBeforeFirebaseSignOut: suspend () -> Unit = {},
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                onBeforeFirebaseSignOut()
                credentialManager?.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                workspaceTokenCache.clear()
                workspaceNegativeOutcomeCache.clear()
                runCatching { Firebase.auth.signOut() }
                if (context != null) {
                    val appCtx = context.applicationContext
                    runCatching {
                        val container = com.example.core.AioContainer.getInstance(appCtx)
                        container.webSessionVault.clearAllSessions()
                        container.localMediaProxy.clearAllForSignOut()
                        if (clearThirdPartyVaultKeys) {
                            container.keyVault.clearAllSecrets()
                        }
                    }
                }
                com.example.engine.AioAuthEventBus.clearWebAuthData(context)
                onSignOutComplete()
            }
        }
    }
}

private data class CachedWorkspaceAuth(
    val accessToken: String,
    val grantedScopes: Set<String>,
    val cachedAtMillis: Long
)

private data class CachedNegativeWorkspaceAuth(
    val outcome: WorkspaceAuthOutcome,
    val cachedAtMillis: Long
)

private const val WORKSPACE_TOKEN_CACHE_TTL_MS = 20L * 60_000L
private const val WORKSPACE_NEEDS_CONSENT_CACHE_TTL_MS = 3L * 60_000L
private const val WORKSPACE_UNAVAILABLE_CACHE_TTL_MS = 45_000L
private const val WORKSPACE_AUTH_IPC_TIMEOUT_MS = 8_000L
private val workspaceAuthMutex = Mutex()
private val workspaceTokenCache = ConcurrentHashMap<String, CachedWorkspaceAuth>()
private val workspaceNegativeOutcomeCache = ConcurrentHashMap<String, CachedNegativeWorkspaceAuth>()

private fun workspaceCacheKey(scopes: List<String>, accountEmail: String?): String {
    val cleanScopes = scopes.map { it.trim() }.filter { it.isNotEmpty() }.sorted().joinToString("|")
    val cleanAccount = accountEmail?.trim()?.lowercase().orEmpty()
    return "$cleanAccount::$cleanScopes"
}

/**
 * Fast non-blocking check of whether [scopes] are already known authorized in memory for [accountEmail].
 */
fun hasCachedWorkspaceConsent(
    scopes: List<String>,
    accountEmail: String? = null
): Boolean {
    if (scopes.isEmpty()) return false
    val key = workspaceCacheKey(scopes, accountEmail)
    val cached = workspaceTokenCache[key] ?: return false
    return System.currentTimeMillis() - cached.cachedAtMillis < WORKSPACE_TOKEN_CACHE_TTL_MS
}

fun clearWorkspaceAuthCaches() {
    workspaceTokenCache.clear()
    workspaceNegativeOutcomeCache.clear()
}

/**
 * Requests OAuth access tokens for Google Drive, Calendar, and Gmail using Google Identity AuthorizationClient.
 * Serializes concurrent refresh/authorization requests with [workspaceAuthMutex], bounds Play Services IPC
 * with timeouts, and supports clean token invalidation via [invalidateAndReauthorizeWorkspaceScopes] on HTTP 401.
 */
suspend fun authorizeWorkspaceScopes(
    context: Context,
    scopes: List<String>,
    accountEmail: String? = null,
    bypassNegativeCache: Boolean = false
): WorkspaceAuthOutcome = withContext(Dispatchers.IO) {
    if (!isNetworkOnline(context)) {
        return@withContext WorkspaceAuthOutcome.Unavailable("Offline — connect to internet to authorize Google Workspace.")
    }
    if (scopes.isEmpty()) {
        return@withContext WorkspaceAuthOutcome.Unavailable("No Google Workspace scopes requested.")
    }
    val key = workspaceCacheKey(scopes, accountEmail)
    val now = System.currentTimeMillis()
    workspaceTokenCache[key]?.let { cached ->
        if (now - cached.cachedAtMillis < WORKSPACE_TOKEN_CACHE_TTL_MS) {
            return@withContext WorkspaceAuthOutcome.Authorized(
                accessToken = cached.accessToken,
                grantedScopes = cached.grantedScopes
            )
        }
    }
    if (!bypassNegativeCache) {
        workspaceNegativeOutcomeCache[key]?.let { neg ->
            val ttl = when (neg.outcome) {
                is WorkspaceAuthOutcome.NeedsConsent -> WORKSPACE_NEEDS_CONSENT_CACHE_TTL_MS
                else -> WORKSPACE_UNAVAILABLE_CACHE_TTL_MS
            }
            if (now - neg.cachedAtMillis < ttl) {
                return@withContext neg.outcome
            }
        }
    }

    workspaceAuthMutex.withLock {
        val lockNow = System.currentTimeMillis()
        val cached = workspaceTokenCache[key]
        if (cached != null && lockNow - cached.cachedAtMillis < WORKSPACE_TOKEN_CACHE_TTL_MS) {
            return@withLock WorkspaceAuthOutcome.Authorized(
                accessToken = cached.accessToken,
                grantedScopes = cached.grantedScopes
            )
        }
        if (!bypassNegativeCache) {
            val neg = workspaceNegativeOutcomeCache[key]
            if (neg != null) {
                val ttl = when (neg.outcome) {
                    is WorkspaceAuthOutcome.NeedsConsent -> WORKSPACE_NEEDS_CONSENT_CACHE_TTL_MS
                    else -> WORKSPACE_UNAVAILABLE_CACHE_TTL_MS
                }
                if (lockNow - neg.cachedAtMillis < ttl) {
                    return@withLock neg.outcome
                }
            }
        }
        authorizeWorkspaceScopesLocked(context, scopes, accountEmail, key)
    }
}

/**
 * Clears a stale OAuth access token via [GoogleAuthUtil.clearToken] and silently requests a fresh
 * token under the single-flight [workspaceAuthMutex]. Used on HTTP 401 responses before failing.
 */
suspend fun invalidateAndReauthorizeWorkspaceScopes(
    context: Context,
    staleAccessToken: String,
    scopes: List<String>,
    accountEmail: String? = null
): WorkspaceAuthOutcome = withContext(Dispatchers.IO) {
    if (!isNetworkOnline(context)) {
        return@withContext WorkspaceAuthOutcome.Unavailable("Offline — connect to internet to refresh Google Workspace token.")
    }
    if (scopes.isEmpty()) {
        return@withContext WorkspaceAuthOutcome.Unavailable("No Google Workspace scopes requested.")
    }
    val key = workspaceCacheKey(scopes, accountEmail)
    workspaceAuthMutex.withLock {
        workspaceTokenCache.remove(key)
        workspaceNegativeOutcomeCache.remove(key)
        if (staleAccessToken.isNotBlank()) {
            runCatching { GoogleAuthUtil.clearToken(context.applicationContext, staleAccessToken) }
                .onFailure { Log.w(TAG, "clearToken best-effort warning: ${it.message}") }
        }
        authorizeWorkspaceScopesLocked(context, scopes, accountEmail, key)
    }
}

private suspend fun authorizeWorkspaceScopesLocked(
    context: Context,
    scopes: List<String>,
    accountEmail: String?,
    cacheKey: String
): WorkspaceAuthOutcome {
    return try {
        val builder = AuthorizationRequest.builder()
            .setRequestedScopes(scopes.map { Scope(it) })
        val cleanEmail = accountEmail?.trim().orEmpty()
        if (cleanEmail.isNotBlank()) {
            builder.setAccount(Account(cleanEmail, "com.google"))
        }
        val result = withTimeoutOrNull(WORKSPACE_AUTH_IPC_TIMEOUT_MS) {
            Identity.getAuthorizationClient(context)
                .authorize(builder.build())
                .await()
        } ?: return WorkspaceAuthOutcome.Unavailable(
            "Google Workspace authorization timed out. You can continue chatting or retry in Account & Connections."
        ).also { outcome ->
            workspaceNegativeOutcomeCache[cacheKey] = CachedNegativeWorkspaceAuth(outcome, System.currentTimeMillis())
        }

        if (result.hasResolution()) {
            val sender = result.pendingIntent?.intentSender
            if (sender != null) {
                return WorkspaceAuthOutcome.NeedsConsent(sender).also { outcome ->
                    workspaceNegativeOutcomeCache[cacheKey] = CachedNegativeWorkspaceAuth(outcome, System.currentTimeMillis())
                }
            }
        }
        val token = result.accessToken
        if (!token.isNullOrBlank()) {
            val granted = result.grantedScopes.toSet()
            workspaceNegativeOutcomeCache.remove(cacheKey)
            workspaceTokenCache[cacheKey] = CachedWorkspaceAuth(
                accessToken = token,
                grantedScopes = granted,
                cachedAtMillis = System.currentTimeMillis()
            )
            return WorkspaceAuthOutcome.Authorized(
                accessToken = token,
                grantedScopes = granted
            )
        }
        WorkspaceAuthOutcome.Unavailable("Google Workspace access token was empty. Try granting permissions in Settings.").also { outcome ->
            workspaceNegativeOutcomeCache[cacheKey] = CachedNegativeWorkspaceAuth(outcome, System.currentTimeMillis())
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val rawMsg = e.localizedMessage.orEmpty()
        Log.w(TAG, "Workspace scope authorization failed: $rawMsg")
        val friendly = when {
            rawMsg.contains("403", ignoreCase = true) ||
                rawMsg.contains("access_denied", ignoreCase = true) ||
                rawMsg.contains("verification", ignoreCase = true) ->
                "Blocked by Google OAuth verification (403). Add your Gmail as a Test User in Google Cloud OAuth Consent Screen or use local/native fallbacks."
            rawMsg.contains("DEVELOPER_ERROR", ignoreCase = true) || rawMsg.contains("10:", ignoreCase = true) ->
                "OAuth SHA-1 / Package ID mismatch (DEVELOPER_ERROR). Check Account & Connections -> 403 Troubleshooter."
            else -> rawMsg.ifBlank { "Google Workspace authorization unavailable." }
        }
        WorkspaceAuthOutcome.Unavailable(friendly).also { outcome ->
            workspaceNegativeOutcomeCache[cacheKey] = CachedNegativeWorkspaceAuth(outcome, System.currentTimeMillis())
        }
    }
}

fun parseWorkspaceAuthorizationResult(
    context: Context,
    data: Intent?
): WorkspaceAuthOutcome {
    if (data == null) {
        return WorkspaceAuthOutcome.Unavailable("Google Workspace permission request was cancelled.")
    }
    return try {
        val result = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
        val token = result.accessToken
        if (!token.isNullOrBlank()) {
            workspaceNegativeOutcomeCache.clear()
            WorkspaceAuthOutcome.Authorized(
                accessToken = token,
                grantedScopes = result.grantedScopes.toSet()
            )
        } else {
            WorkspaceAuthOutcome.Unavailable("Google did not return a Workspace access token.")
        }
    } catch (e: Exception) {
        WorkspaceAuthOutcome.Unavailable(e.localizedMessage ?: "Workspace consent failed.")
    }
}

/**
 * Downloads the user's Google profile photo to internal storage so avatar display + Obsidian adaptive accent
 * persist reliably offline, then extracts rich tonal accent seeds from the image.
 */
suspend fun syncGoogleAvatarAndAccent(
    context: Context,
    photoUrl: String?,
    uid: String,
    httpClient: OkHttpClient
): GoogleAvatarSyncResult? = withContext(Dispatchers.IO) {
    if (uid.isBlank()) return@withContext null
    val destFile = File(context.applicationContext.filesDir, "google_avatar_${uid.take(32)}.jpg")

    val resolvedUrl = photoUrl?.trim().orEmpty().let { raw ->
        if (raw.contains("lh3.googleusercontent.com") && raw.contains("=s96-c")) {
            raw.replace("=s96-c", "=s256-c")
        } else raw
    }

    if (resolvedUrl.isNotBlank() && isNetworkOnline(context)) {
        runCatching {
            val req = Request.Builder().url(resolvedUrl).build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val bytes = resp.body?.bytes()
                    if (bytes != null && bytes.isNotEmpty()) {
                        destFile.writeBytes(bytes)
                    }
                }
            }
        }
    }

    if (!destFile.exists() || destFile.length() == 0L) return@withContext null

    val bitmap = runCatching {
        BitmapFactory.decodeFile(destFile.absolutePath)
    }.getOrNull() ?: return@withContext null

    val (primaryArgb, secondaryArgb) = WallpaperThemeExtractor.extractSeedColorsFromBitmap(bitmap)
    runCatching { bitmap.recycle() }
    GoogleAvatarSyncResult(
        localPath = destFile.absolutePath,
        primaryArgb = primaryArgb,
        secondaryArgb = secondaryArgb
    )
}

/**
 * Reads the active APK signing certificate SHA-1 and SHA-256 fingerprints at runtime so the user
 * can verify Firebase / Google OAuth client registration and AIO safe_builds signature identity.
 */
@Suppress("DEPRECATION")
fun readRuntimeSigningSha1AndSha256(context: Context): Pair<String, String> = runCatching {
    val pm = context.packageManager
    val pkgName = context.packageName
    val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val info = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNING_CERTIFICATES)
        val signingInfo = info.signingInfo
        if (signingInfo?.hasMultipleSigners() == true) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo?.signingCertificateHistory
        }
    } else {
        pm.getPackageInfo(pkgName, PackageManager.GET_SIGNATURES).signatures
    }
    val certBytes = signatures?.firstOrNull()?.toByteArray() ?: return@runCatching "" to ""
    fun digestHex(algo: String): String =
        MessageDigest.getInstance(algo).digest(certBytes).joinToString(":") { "%02X".format(it) }
    digestHex("SHA-1") to digestHex("SHA-256")
}.getOrDefault("" to "")

