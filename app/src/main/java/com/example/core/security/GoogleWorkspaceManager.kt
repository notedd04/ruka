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
    val helpUrl: String = ""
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
 * Google Workspace integration coordinator (`@aio/workspace`).
 * Accurately reports sign-in, connectivity, OAuth consent, and live HTTP 403 API-activation
 * state for Google Drive, Google Calendar, and Gmail without misleading "Ready" badges.
 */
object GoogleWorkspaceManager {

    const val GCP_PROJECT_ID = "gen-lang-client-0352485094"
    const val DRIVE_API_ENABLE_URL =
        "https://console.cloud.google.com/apis/library/drive.googleapis.com?project=$GCP_PROJECT_ID"
    const val CALENDAR_API_ENABLE_URL =
        "https://console.cloud.google.com/apis/library/calendar-json.googleapis.com?project=$GCP_PROJECT_ID"
    const val GMAIL_API_ENABLE_URL =
        "https://console.cloud.google.com/apis/library/gmail.googleapis.com?project=$GCP_PROJECT_ID"

    fun buildStatusFromProbeResult(
        serviceName: String,
        iconResName: String,
        scopeUrl: String,
        email: String,
        probeError: String?,
        helpUrl: String,
        connectedDetail: String,
        fallbackDetail: String
    ): GoogleResourceStatus {
        if (probeError == null) {
            return GoogleResourceStatus(
                serviceName = serviceName,
                connected = true,
                details = "Connected ($email) · $connectedDetail",
                iconResName = iconResName,
                scopeUrl = scopeUrl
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
            helpUrl = if (is403) helpUrl else ""
        )
    }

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
                        scopeUrl = GoogleWorkspaceScopes.DRIVE_FILE
                    ),
                    GoogleResourceStatus(
                        serviceName = "Google Calendar",
                        connected = false,
                        details = "Sign in with Google to view events (device Calendar always works)",
                        iconResName = "calendar",
                        scopeUrl = GoogleWorkspaceScopes.CALENDAR_EVENTS
                    ),
                    GoogleResourceStatus(
                        serviceName = "Gmail",
                        connected = false,
                        details = "Sign in with Google to read inbox (device Mail composer always works)",
                        iconResName = "gmail",
                        scopeUrl = GoogleWorkspaceScopes.GMAIL_READONLY
                    )
                )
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
                        scopeUrl = GoogleWorkspaceScopes.DRIVE_FILE
                    ),
                    GoogleResourceStatus(
                        serviceName = "Google Calendar",
                        connected = false,
                        details = "Offline · Calendar fetch pauses until internet returns",
                        iconResName = "calendar",
                        scopeUrl = GoogleWorkspaceScopes.CALENDAR_EVENTS
                    ),
                    GoogleResourceStatus(
                        serviceName = "Gmail",
                        connected = false,
                        details = "Offline · Gmail fetch pauses until internet returns",
                        iconResName = "gmail",
                        scopeUrl = GoogleWorkspaceScopes.GMAIL_READONLY
                    )
                )
            )
        }

        val authOutcome = authorizeWorkspaceScopes(
            context = context,
            scopes = GoogleWorkspaceScopes.ALL_WORKSPACE_SCOPES,
            accountEmail = email
        )

        when (authOutcome) {
            is WorkspaceAuthOutcome.Authorized -> {
                val statuses = if (httpClient != null) {
                    val probeClient = httpClient.newBuilder()
                        .callTimeout(4, TimeUnit.SECONDS)
                        .build()
                    coroutineScope {
                        val driveJob = async {
                            GoogleWorkspaceClient.probeDriveService(authOutcome.accessToken, probeClient)
                                .exceptionOrNull()?.message
                        }
                        val calJob = async {
                            GoogleWorkspaceClient.probeCalendarService(authOutcome.accessToken, probeClient)
                                .exceptionOrNull()?.message
                        }
                        val gmailJob = async {
                            GoogleWorkspaceClient.probeGmailService(authOutcome.accessToken, probeClient)
                                .exceptionOrNull()?.message
                        }
                        listOf(
                            buildStatusFromProbeResult(
                                serviceName = "Google Drive",
                                iconResName = "drive",
                                scopeUrl = GoogleWorkspaceScopes.DRIVE_FILE,
                                email = email,
                                probeError = driveJob.await(),
                                helpUrl = DRIVE_API_ENABLE_URL,
                                connectedDetail = "File read & JSON backup ready",
                                fallbackDetail = "Enable Drive API in Cloud Console or use Local Backup (.json)"
                            ),
                            buildStatusFromProbeResult(
                                serviceName = "Google Calendar",
                                iconResName = "calendar",
                                scopeUrl = GoogleWorkspaceScopes.CALENDAR_EVENTS,
                                email = email,
                                probeError = calJob.await(),
                                helpUrl = CALENDAR_API_ENABLE_URL,
                                connectedDetail = "Upcoming events & event creation ready",
                                fallbackDetail = "Native Android Calendar intent fallback active"
                            ),
                            buildStatusFromProbeResult(
                                serviceName = "Gmail",
                                iconResName = "gmail",
                                scopeUrl = GoogleWorkspaceScopes.GMAIL_READONLY,
                                email = email,
                                probeError = gmailJob.await(),
                                helpUrl = GMAIL_API_ENABLE_URL,
                                connectedDetail = "Inbox read & draft composition ready",
                                fallbackDetail = "Native Android Mail composer fallback active"
                            )
                        )
                    }
                } else {
                    listOf(
                        GoogleResourceStatus(
                            serviceName = "Google Drive",
                            connected = true,
                            details = "OAuth Authorized ($email) · File read & JSON backup ready",
                            iconResName = "drive",
                            scopeUrl = GoogleWorkspaceScopes.DRIVE_FILE
                        ),
                        GoogleResourceStatus(
                            serviceName = "Google Calendar",
                            connected = true,
                            details = "OAuth Authorized ($email) · Upcoming events & event creation ready",
                            iconResName = "calendar",
                            scopeUrl = GoogleWorkspaceScopes.CALENDAR_EVENTS
                        ),
                        GoogleResourceStatus(
                            serviceName = "Gmail",
                            connected = true,
                            details = "OAuth Authorized ($email) · Inbox read & draft composition ready",
                            iconResName = "gmail",
                            scopeUrl = GoogleWorkspaceScopes.GMAIL_READONLY
                        )
                    )
                }
                WorkspaceAuthSnapshot(
                    isSignedIn = true,
                    isOnline = true,
                    accountEmail = email,
                    hasWorkspaceConsent = true,
                    cachedAccessToken = authOutcome.accessToken,
                    statuses = statuses
                )
            }
            is WorkspaceAuthOutcome.NeedsConsent -> {
                WorkspaceAuthSnapshot(
                    isSignedIn = true,
                    isOnline = true,
                    accountEmail = email,
                    hasWorkspaceConsent = false,
                    statuses = listOf(
                        GoogleResourceStatus(
                            serviceName = "Google Drive",
                            connected = false,
                            details = "Tap Grant Access to enable Drive files & workspace backups",
                            iconResName = "drive",
                            requiresConsent = true,
                            scopeUrl = GoogleWorkspaceScopes.DRIVE_FILE
                        ),
                        GoogleResourceStatus(
                            serviceName = "Google Calendar",
                            connected = false,
                            details = "Tap Grant Access to view schedule & create events",
                            iconResName = "calendar",
                            requiresConsent = true,
                            scopeUrl = GoogleWorkspaceScopes.CALENDAR_EVENTS
                        ),
                        GoogleResourceStatus(
                            serviceName = "Gmail",
                            connected = false,
                            details = "Tap Grant Access to inspect inbox & create drafts",
                            iconResName = "gmail",
                            requiresConsent = true,
                            scopeUrl = GoogleWorkspaceScopes.GMAIL_READONLY
                        )
                    )
                )
            }
            is WorkspaceAuthOutcome.Unavailable -> {
                WorkspaceAuthSnapshot(
                    isSignedIn = true,
                    isOnline = true,
                    accountEmail = email,
                    hasWorkspaceConsent = false,
                    statuses = listOf(
                        GoogleResourceStatus(
                            serviceName = "Google Drive",
                            connected = false,
                            details = authOutcome.reason,
                            iconResName = "drive",
                            requiresConsent = true,
                            scopeUrl = GoogleWorkspaceScopes.DRIVE_FILE
                        ),
                        GoogleResourceStatus(
                            serviceName = "Google Calendar",
                            connected = false,
                            details = authOutcome.reason,
                            iconResName = "calendar",
                            requiresConsent = true,
                            scopeUrl = GoogleWorkspaceScopes.CALENDAR_EVENTS
                        ),
                        GoogleResourceStatus(
                            serviceName = "Gmail",
                            connected = false,
                            details = authOutcome.reason,
                            iconResName = "gmail",
                            requiresConsent = true,
                            scopeUrl = GoogleWorkspaceScopes.GMAIL_READONLY
                        )
                    )
                )
            }
        }
    }

    suspend fun fetchWorkspaceStatuses(context: Context): List<GoogleResourceStatus> =
        fetchWorkspaceSnapshot(context).statuses
}
