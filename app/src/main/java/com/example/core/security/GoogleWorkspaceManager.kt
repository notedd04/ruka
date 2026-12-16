package com.example.core.security

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

data class GoogleResourceStatus(
    val serviceName: String,
    val connected: Boolean,
    val details: String,
    val iconResName: String,
    val requiresConsent: Boolean = false,
    val scopeUrl: String = "",
    val apiBlocked: Boolean = false,
    val helpUrl: String = "",
    val serviceKey: String = iconResName,
    val actionUrl: String = ""
)

data class WorkspaceAuthSnapshot(
    val isSignedIn: Boolean = false,
    val isOnline: Boolean = true,
    val accountEmail: String = "",
    val hasWorkspaceConsent: Boolean = false,
    val cachedAccessToken: String = "",
    val statuses: List<GoogleResourceStatus> = emptyList()
)

/**
 * Google Workspace & Ecosystem coordinator (`@aio/workspace`).
 * Requests and probes OAuth scopes incrementally per service (Drive, Docs, Calendar, Gmail) so one
 * restricted or unverified scope never blocks the rest, alongside native-ready Google Maps & Labs.
 */
object GoogleWorkspaceManager {

    const val GCP_PROJECT_ID = "gen-lang-client-0352485094"
    const val DRIVE_API_ENABLE_URL =
        "https://console.cloud.google.com/apis/library/drive.googleapis.com?project=$GCP_PROJECT_ID"
    const val DOCS_API_ENABLE_URL =
        "https://console.cloud.google.com/apis/library/docs.googleapis.com?project=$GCP_PROJECT_ID"
    const val CALENDAR_API_ENABLE_URL =
        "https://console.cloud.google.com/apis/library/calendar-json.googleapis.com?project=$GCP_PROJECT_ID"
    const val GMAIL_API_ENABLE_URL =
        "https://console.cloud.google.com/apis/library/gmail.googleapis.com?project=$GCP_PROJECT_ID"
    const val OAUTH_CONSENT_SCREEN_URL =
        "https://console.cloud.google.com/apis/credentials/consent?project=$GCP_PROJECT_ID"
    const val GCP_CREDENTIALS_URL =
        "https://console.cloud.google.com/apis/credentials?project=$GCP_PROJECT_ID"
    const val GOOGLE_MAPS_URL = "https://maps.google.com"
    const val GOOGLE_LABS_URL = "https://labs.google/"

    fun buildStatusFromProbeResult(
        serviceName: String,
        iconResName: String,
        scopeUrl: String,
        email: String,
        probeError: String?,
        helpUrl: String,
        connectedDetail: String,
        fallbackDetail: String,
        serviceKey: String = iconResName,
        actionUrl: String = ""
    ): GoogleResourceStatus {
        if (probeError == null) {
            return GoogleResourceStatus(
                serviceName = serviceName,
                connected = true,
                details = "Connected ($email) · $connectedDetail",
                iconResName = iconResName,
                scopeUrl = scopeUrl,
                serviceKey = serviceKey,
                actionUrl = actionUrl
            )
        }
        val is403 = GoogleWorkspaceClient.isApiActivationOrVerification403(probeError)
        return GoogleResourceStatus(
            serviceName = serviceName,
            connected = false,
            details = if (is403) "$serviceName API blocked (403) · $fallbackDetail" else probeError,
            iconResName = iconResName,
            scopeUrl = scopeUrl,
            apiBlocked = is403,
            helpUrl = if (is403) helpUrl else "",
            serviceKey = serviceKey,
            actionUrl = actionUrl
        )
    }

    private fun baseMapsAndLabsStatuses(): List<GoogleResourceStatus> = listOf(
        GoogleResourceStatus(
            serviceName = "Google Maps",
            connected = true,
            details = "Ready · Place search, geocoding & Turn-by-turn navigation intents",
            iconResName = "maps",
            serviceKey = "maps",
            actionUrl = GOOGLE_MAPS_URL
        ),
        GoogleResourceStatus(
            serviceName = "Google Labs & Colab",
            connected = true,
            details = "Ready · AI Studio, NotebookLM, Colab GPU notebooks & Experiments",
            iconResName = "labs",
            serviceKey = "labs",
            actionUrl = GOOGLE_LABS_URL
        )
    )

    suspend fun fetchWorkspaceSnapshot(
        context: Context,
        cachedEmail: String = "",
        httpClient: OkHttpClient? = null
    ): WorkspaceAuthSnapshot = withContext(Dispatchers.IO) {
        val user = safeCurrentFirebaseUser(context)
        val email = user?.email?.takeIf { it.isNotBlank() } ?: cachedEmail.takeIf { it.isNotBlank() }.orEmpty()
        val isAuthed = user != null
        val online = isNetworkOnline(context)

        if (!isAuthed) {
            return@withContext WorkspaceAuthSnapshot(
                isSignedIn = false,
                isOnline = online,
                accountEmail = "",
                hasWorkspaceConsent = false,
                statuses = listOf(
                    GoogleResourceStatus(
                        serviceName = "Google Drive",
                        connected = false,
                        details = "Sign in with Google to sync Drive, or use Local Backup (.json) below",
                        iconResName = "drive",
                        scopeUrl = GoogleWorkspaceScopes.DRIVE_FILE,
                        serviceKey = "drive",
                        actionUrl = "https://drive.google.com"
                    ),
                    GoogleResourceStatus(
                        serviceName = "Google Docs",
                        connected = false,
                        details = "Sign in with Google to create & read cloud Docs directly from chat",
                        iconResName = "docs",
                        scopeUrl = GoogleWorkspaceScopes.DOCUMENTS,
                        serviceKey = "docs",
                        actionUrl = "https://docs.google.com"
                    ),
                    GoogleResourceStatus(
                        serviceName = "Google Calendar",
                        connected = false,
                        details = "Sign in with Google to view events (device Calendar always works)",
                        iconResName = "calendar",
                        scopeUrl = GoogleWorkspaceScopes.CALENDAR_EVENTS,
                        serviceKey = "calendar"
                    ),
                    GoogleResourceStatus(
                        serviceName = "Gmail",
                        connected = false,
                        details = "Sign in with Google to read inbox (device Mail composer always works)",
                        iconResName = "gmail",
                        scopeUrl = GoogleWorkspaceScopes.GMAIL_READONLY,
                        serviceKey = "gmail"
                    )
                ) + baseMapsAndLabsStatuses()
            )
        }

        if (!online) {
            return@withContext WorkspaceAuthSnapshot(
                isSignedIn = true,
                isOnline = false,
                accountEmail = email,
                hasWorkspaceConsent = false,
                statuses = listOf(
                    GoogleResourceStatus(
                        serviceName = "Google Drive",
                        connected = false,
                        details = "Offline · Use Local Backup (.json) or reconnect internet",
                        iconResName = "drive",
                        scopeUrl = GoogleWorkspaceScopes.DRIVE_FILE,
                        serviceKey = "drive"
                    ),
                    GoogleResourceStatus(
                        serviceName = "Google Docs",
                        connected = false,
                        details = "Offline · Docs sync pauses until internet returns",
                        iconResName = "docs",
                        scopeUrl = GoogleWorkspaceScopes.DOCUMENTS,
                        serviceKey = "docs"
                    ),
                    GoogleResourceStatus(
                        serviceName = "Google Calendar",
                        connected = false,
                        details = "Offline · Device Calendar composer still works",
                        iconResName = "calendar",
                        scopeUrl = GoogleWorkspaceScopes.CALENDAR_EVENTS,
                        serviceKey = "calendar"
                    ),
                    GoogleResourceStatus(
                        serviceName = "Gmail",
                        connected = false,
                        details = "Offline · Device Mail composer still works",
                        iconResName = "gmail",
                        scopeUrl = GoogleWorkspaceScopes.GMAIL_READONLY,
                        serviceKey = "gmail"
                    )
                ) + baseMapsAndLabsStatuses()
            )
        }

        val probeClient = httpClient?.newBuilder()?.callTimeout(4, TimeUnit.SECONDS)?.build()

        suspend fun evaluateService(
            serviceName: String,
            serviceKey: String,
            iconResName: String,
            scopes: List<String>,
            primaryScope: String,
            helpUrl: String,
            connectedDetail: String,
            consentPrompt: String,
            fallbackDetail: String,
            actionUrl: String = "",
            probeFn: suspend (String, OkHttpClient, (suspend (String) -> String?)?) -> Result<Any?>
        ): Pair<String?, GoogleResourceStatus> {
            return when (val outcome = authorizeWorkspaceScopes(context, scopes, email)) {
                is WorkspaceAuthOutcome.Authorized -> {
                    var latestToken = outcome.accessToken
                    val refreshFn: suspend (String) -> String? = { stale ->
                        when (val reauth = invalidateAndReauthorizeWorkspaceScopes(context, stale, scopes, email)) {
                            is WorkspaceAuthOutcome.Authorized -> {
                                latestToken = reauth.accessToken
                                reauth.accessToken
                            }
                            else -> null
                        }
                    }
                    val err = if (probeClient != null) {
                        probeFn(outcome.accessToken, probeClient, refreshFn).exceptionOrNull()?.message
                    } else null
                    val st = buildStatusFromProbeResult(
                        serviceName = serviceName,
                        iconResName = iconResName,
                        scopeUrl = primaryScope,
                        email = email,
                        probeError = err,
                        helpUrl = helpUrl,
                        connectedDetail = connectedDetail,
                        fallbackDetail = fallbackDetail,
                        serviceKey = serviceKey,
                        actionUrl = actionUrl
                    )
                    latestToken to st
                }
                is WorkspaceAuthOutcome.NeedsConsent -> {
                    null to GoogleResourceStatus(
                        serviceName = serviceName,
                        connected = false,
                        details = consentPrompt,
                        iconResName = iconResName,
                        requiresConsent = true,
                        scopeUrl = primaryScope,
                        serviceKey = serviceKey,
                        actionUrl = actionUrl
                    )
                }
                is WorkspaceAuthOutcome.Unavailable -> {
                    val is403 = GoogleWorkspaceClient.isApiActivationOrVerification403(outcome.reason)
                    null to GoogleResourceStatus(
                        serviceName = serviceName,
                        connected = false,
                        details = outcome.reason,
                        iconResName = iconResName,
                        requiresConsent = !is403,
                        scopeUrl = primaryScope,
                        apiBlocked = is403,
                        helpUrl = if (is403) OAUTH_CONSENT_SCREEN_URL else "",
                        serviceKey = serviceKey,
                        actionUrl = actionUrl
                    )
                }
            }
        }

        val results = coroutineScope {
            val driveJob = async {
                evaluateService(
                    serviceName = "Google Drive",
                    serviceKey = "drive",
                    iconResName = "drive",
                    scopes = GoogleWorkspaceScopes.DRIVE_SCOPES,
                    primaryScope = GoogleWorkspaceScopes.DRIVE_FILE,
                    helpUrl = DRIVE_API_ENABLE_URL,
                    connectedDetail = "File read & JSON backup ready",
                    consentPrompt = "Tap Connect Drive to allow workspace backups & file listing",
                    fallbackDetail = "Enable Drive API / add Test User in GCP, or use Local Backup (.json)",
                    actionUrl = "https://drive.google.com",
                    probeFn = { token, client, refresh -> GoogleWorkspaceClient.probeDriveService(token, client, refresh) }
                )
            }
            val docsJob = async {
                evaluateService(
                    serviceName = "Google Docs",
                    serviceKey = "docs",
                    iconResName = "docs",
                    scopes = GoogleWorkspaceScopes.DOCS_SCOPES,
                    primaryScope = GoogleWorkspaceScopes.DOCUMENTS,
                    helpUrl = DOCS_API_ENABLE_URL,
                    connectedDetail = "Create, append & read Google Docs in chat",
                    consentPrompt = "Tap Connect Docs to let AIO draft & summarize Google Docs",
                    fallbackDetail = "Enable Docs API / add Test User in GCP or export Markdown",
                    actionUrl = "https://docs.google.com",
                    probeFn = { token, client, refresh -> GoogleWorkspaceClient.probeDocsService(token, client, refresh) }
                )
            }
            val calJob = async {
                evaluateService(
                    serviceName = "Google Calendar",
                    serviceKey = "calendar",
                    iconResName = "calendar",
                    scopes = GoogleWorkspaceScopes.CALENDAR_SCOPES,
                    primaryScope = GoogleWorkspaceScopes.CALENDAR_EVENTS,
                    helpUrl = CALENDAR_API_ENABLE_URL,
                    connectedDetail = "Upcoming events & event creation ready",
                    consentPrompt = "Tap Connect Calendar to sync upcoming events",
                    fallbackDetail = "Native Android Calendar intent fallback active",
                    probeFn = { token, client, refresh -> GoogleWorkspaceClient.probeCalendarService(token, client, refresh) }
                )
            }
            val gmailJob = async {
                evaluateService(
                    serviceName = "Gmail",
                    serviceKey = "gmail",
                    iconResName = "gmail",
                    scopes = GoogleWorkspaceScopes.GMAIL_SCOPES,
                    primaryScope = GoogleWorkspaceScopes.GMAIL_READONLY,
                    helpUrl = GMAIL_API_ENABLE_URL,
                    connectedDetail = "Inbox read & draft composition ready",
                    consentPrompt = "Tap Connect Gmail to read & draft emails (sensitive scope)",
                    fallbackDetail = "Native Android Mail composer fallback active",
                    probeFn = { token, client, refresh -> GoogleWorkspaceClient.probeGmailService(token, client, refresh) }
                )
            }
            listOf(driveJob.await(), docsJob.await(), calJob.await(), gmailJob.await())
        }

        val firstToken = results.firstNotNullOfOrNull { it.first }.orEmpty()
        val oauthStatuses = results.map { it.second }
        val allConnected = oauthStatuses.all { it.connected }

        WorkspaceAuthSnapshot(
            isSignedIn = true,
            isOnline = true,
            accountEmail = email,
            hasWorkspaceConsent = allConnected || oauthStatuses.any { it.connected },
            cachedAccessToken = firstToken,
            statuses = oauthStatuses + baseMapsAndLabsStatuses()
        )
    }

    suspend fun fetchWorkspaceStatuses(context: Context): List<GoogleResourceStatus> =
        fetchWorkspaceSnapshot(context).statuses
}
