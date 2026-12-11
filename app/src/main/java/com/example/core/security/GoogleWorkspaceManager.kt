package com.example.core.security

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class GoogleResourceStatus(
    val serviceName: String,
    val connected: Boolean,
    val details: String,
    val iconResName: String,
    val requiresConsent: Boolean = false,
    val scopeUrl: String = ""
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
 * Accurately reports sign-in, connectivity, and OAuth consent state for Google Drive,
 * Google Calendar, and Gmail without reporting unverified "Connected" badges.
 */
object GoogleWorkspaceManager {

    suspend fun fetchWorkspaceSnapshot(
        context: Context,
        cachedEmail: String = ""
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
                        details = "Sign in with Google to save backups and inspect Drive files",
                        iconResName = "drive",
                        scopeUrl = GoogleWorkspaceScopes.DRIVE_FILE
                    ),
                    GoogleResourceStatus(
                        serviceName = "Google Calendar",
                        connected = false,
                        details = "Sign in with Google to view upcoming events and add reminders",
                        iconResName = "calendar",
                        scopeUrl = GoogleWorkspaceScopes.CALENDAR_EVENTS
                    ),
                    GoogleResourceStatus(
                        serviceName = "Gmail",
                        connected = false,
                        details = "Sign in with Google to read summaries and compose drafts",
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
                        details = "Offline · Drive sync pauses until internet returns",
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
                WorkspaceAuthSnapshot(
                    isSignedIn = true,
                    isOnline = true,
                    accountEmail = email,
                    hasWorkspaceConsent = true,
                    cachedAccessToken = authOutcome.accessToken,
                    statuses = listOf(
                        GoogleResourceStatus(
                            serviceName = "Google Drive",
                            connected = true,
                            details = "Connected ($email) · File read & JSON backup ready",
                            iconResName = "drive",
                            scopeUrl = GoogleWorkspaceScopes.DRIVE_FILE
                        ),
                        GoogleResourceStatus(
                            serviceName = "Google Calendar",
                            connected = true,
                            details = "Connected ($email) · Upcoming events & event creation ready",
                            iconResName = "calendar",
                            scopeUrl = GoogleWorkspaceScopes.CALENDAR_EVENTS
                        ),
                        GoogleResourceStatus(
                            serviceName = "Gmail",
                            connected = true,
                            details = "Connected ($email) · Inbox read & draft composition ready",
                            iconResName = "gmail",
                            scopeUrl = GoogleWorkspaceScopes.GMAIL_READONLY
                        )
                    )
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
