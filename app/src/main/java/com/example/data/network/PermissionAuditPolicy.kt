package com.example.data.network

enum class AuditSeverity(val label: String) {
    HIGH("High Risk"),
    MEDIUM("Review"),
    INFO("Info")
}

data class AuditRoleInput(
    val id: String,
    val name: String,
    val position: Int,
    val permissions: String
)

data class AuditOverwriteInput(
    val id: String,
    val type: Int,
    val allow: String,
    val deny: String
)

data class AuditChannelInput(
    val id: String,
    val name: String,
    val type: Int,
    val overwrites: List<AuditOverwriteInput> = emptyList()
)

data class PermissionAuditFinding(
    val id: String,
    val severity: AuditSeverity,
    val title: String,
    val detail: String,
    val targetChannelId: String? = null,
    val targetChannelName: String? = null,
    val targetRoleId: String? = null,
    val canHideFromEveryone: Boolean = false
)

data class PermissionAuditReport(
    val guildName: String,
    val totalRoles: Int,
    val totalChannels: Int,
    val highRiskCount: Int,
    val mediumRiskCount: Int,
    val findings: List<PermissionAuditFinding>,
    val summaryLine: String
)

/**
 * Pure Discord permission bitfield and channel overwrite risk auditor.
 */
object PermissionAuditPolicy {
    const val PERM_KICK_MEMBERS = 1L shl 1
    const val PERM_BAN_MEMBERS = 1L shl 2
    const val PERM_ADMINISTRATOR = 1L shl 3
    const val PERM_MANAGE_CHANNELS = 1L shl 4
    const val PERM_MANAGE_GUILD = 1L shl 5
    const val PERM_VIEW_CHANNEL = 1L shl 10
    const val PERM_SEND_MESSAGES = 1L shl 11
    const val PERM_MANAGE_MESSAGES = 1L shl 13
    const val PERM_MENTION_EVERYONE = 1L shl 17
    const val PERM_MANAGE_ROLES = 1L shl 28
    const val PERM_MANAGE_WEBHOOKS = 1L shl 29
    const val PERM_MODERATE_MEMBERS = 1L shl 40

    private val sensitiveChannelTokens = listOf(
        "staff", "mod", "moderator", "admin", "admins", "audit", "mod-log", "modlog",
        "logs", "private", "ticket", "tickets", "reports", "leadership", "executive", "owner"
    )

    fun parseBitfield(raw: String?): Long = raw?.trim()?.toLongOrNull() ?: 0L

    fun hasPermission(bitfield: Long, flag: Long): Boolean = (bitfield and flag) == flag

    fun describeHighImpactPermissions(bitfield: Long): List<String> = buildList {
        if (hasPermission(bitfield, PERM_ADMINISTRATOR)) add("Administrator")
        if (hasPermission(bitfield, PERM_MANAGE_GUILD)) add("Manage Server")
        if (hasPermission(bitfield, PERM_MANAGE_ROLES)) add("Manage Roles")
        if (hasPermission(bitfield, PERM_MANAGE_CHANNELS)) add("Manage Channels")
        if (hasPermission(bitfield, PERM_MANAGE_WEBHOOKS)) add("Manage Webhooks")
        if (hasPermission(bitfield, PERM_BAN_MEMBERS)) add("Ban Members")
        if (hasPermission(bitfield, PERM_KICK_MEMBERS)) add("Kick Members")
        if (hasPermission(bitfield, PERM_MODERATE_MEMBERS)) add("Timeout Members")
        if (hasPermission(bitfield, PERM_MANAGE_MESSAGES)) add("Manage Messages")
        if (hasPermission(bitfield, PERM_MENTION_EVERYONE)) add("Mention @everyone")
    }

    private fun isStaffOrPrivateNamed(channelName: String): Boolean {
        val tokens = channelName.lowercase()
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
            .split(' ')
            .filter { it.isNotBlank() }
        val normalizedJoined = channelName.lowercase().replace(Regex("[^a-z0-9]"), "")
        return sensitiveChannelTokens.any { token ->
            token in tokens || (token.length >= 5 && token in normalizedJoined)
        }
    }

    fun auditServerAccess(
        guildName: String,
        channels: List<AuditChannelInput>,
        roles: List<AuditRoleInput>
    ): PermissionAuditReport {
        val findings = mutableListOf<PermissionAuditFinding>()
        val everyoneRole = roles.firstOrNull { it.name == "@everyone" }
            ?: roles.minByOrNull { it.position }
        val everyoneRoleId = everyoneRole?.id
        val everyonePerms = parseBitfield(everyoneRole?.permissions)
        val everyoneCanViewByDefault = everyoneRole == null || hasPermission(everyonePerms, PERM_VIEW_CHANNEL) ||
            hasPermission(everyonePerms, PERM_ADMINISTRATOR)

        if (everyoneRole != null) {
            val dangerousOnEveryone = describeHighImpactPermissions(everyonePerms)
            if (hasPermission(everyonePerms, PERM_ADMINISTRATOR) ||
                hasPermission(everyonePerms, PERM_MANAGE_GUILD) ||
                hasPermission(everyonePerms, PERM_MANAGE_ROLES) ||
                hasPermission(everyonePerms, PERM_BAN_MEMBERS) ||
                hasPermission(everyonePerms, PERM_MANAGE_WEBHOOKS)
            ) {
                findings.add(
                    PermissionAuditFinding(
                        id = "role_everyone_critical",
                        severity = AuditSeverity.HIGH,
                        title = "@everyone has dangerous server permissions",
                        detail = "Every member inherits: ${dangerousOnEveryone.joinToString(", ")}. Strip administrative/management bits from @everyone immediately.",
                        targetRoleId = everyoneRole.id
                    )
                )
            } else if (hasPermission(everyonePerms, PERM_MENTION_EVERYONE)) {
                findings.add(
                    PermissionAuditFinding(
                        id = "role_everyone_mention",
                        severity = AuditSeverity.MEDIUM,
                        title = "@everyone can ping @everyone / @here",
                        detail = "Any member can send server-wide @everyone pings unless denied per channel.",
                        targetRoleId = everyoneRole.id
                    )
                )
            }
        }

        // Flag roles with Administrator or broad power despite non-admin-sounding names or low hierarchy
        val maxPosition = roles.maxOfOrNull { it.position } ?: 0
        roles.filter { it.id != everyoneRoleId }.forEach { role ->
            val perms = parseBitfield(role.permissions)
            val highImpact = describeHighImpactPermissions(perms)
            val looksPrivilegedName = listOf("admin", "owner", "mod", "staff", "bot", "ruka", "co-owner", "founder", "manager")
                .any { role.name.contains(it, ignoreCase = true) }

            if (hasPermission(perms, PERM_ADMINISTRATOR)) {
                val severity = if (!looksPrivilegedName || (maxPosition >= 4 && role.position <= 1)) {
                    AuditSeverity.HIGH
                } else {
                    AuditSeverity.INFO
                }
                val title = if (severity == AuditSeverity.HIGH) {
                    "Unexpected Administrator grant on @${role.name}"
                } else {
                    "Administrator role: @${role.name}"
                }
                val detail = if (severity == AuditSeverity.HIGH) {
                    "@${role.name} (position ${role.position}) holds full Administrator access despite a non-staff name or low hierarchy rank."
                } else {
                    "@${role.name} holds full Administrator access; verify only trusted staff/bots can receive it."
                }
                findings.add(
                    PermissionAuditFinding(
                        id = "role_admin_${role.id}",
                        severity = severity,
                        title = title,
                        detail = detail,
                        targetRoleId = role.id
                    )
                )
            } else if (!looksPrivilegedName && (
                    hasPermission(perms, PERM_MANAGE_ROLES) ||
                        hasPermission(perms, PERM_MANAGE_GUILD) ||
                        hasPermission(perms, PERM_MANAGE_WEBHOOKS) ||
                        hasPermission(perms, PERM_BAN_MEMBERS)
                    )
            ) {
                findings.add(
                    PermissionAuditFinding(
                        id = "role_broad_${role.id}",
                        severity = AuditSeverity.MEDIUM,
                        title = "Elevated permissions on @${role.name}",
                        detail = "Role holds ${highImpact.joinToString(", ")}. Confirm whether a general/member role really needs this.",
                        targetRoleId = role.id
                    )
                )
            }
        }

        // Audit channels with sensitive names for missing @everyone VIEW_CHANNEL deny overwrite
        channels.forEach { channel ->
            val everyoneOverwrite = everyoneRoleId?.let { eid ->
                channel.overwrites.firstOrNull { it.type == 0 && it.id == eid }
            }
            val allowBits = parseBitfield(everyoneOverwrite?.allow)
            val denyBits = parseBitfield(everyoneOverwrite?.deny)
            val explicitlyDeniesView = hasPermission(denyBits, PERM_VIEW_CHANNEL)
            val explicitlyAllowsView = hasPermission(allowBits, PERM_VIEW_CHANNEL)

            if (isStaffOrPrivateNamed(channel.name)) {
                val exposed = explicitlyAllowsView || (everyoneCanViewByDefault && !explicitlyDeniesView)
                if (exposed) {
                    findings.add(
                        PermissionAuditFinding(
                            id = "ch_exposed_${channel.id}",
                            severity = AuditSeverity.HIGH,
                            title = "#${channel.name} may be visible to @everyone",
                            detail = if (explicitlyAllowsView) {
                                "#${channel.name} looks like a private/staff channel, yet @everyone has an explicit View Channel allow overwrite."
                            } else {
                                "#${channel.name} looks like a private/staff channel and lacks an @everyone View Channel deny overwrite."
                            },
                            targetChannelId = channel.id,
                            targetChannelName = channel.name,
                            canHideFromEveryone = true
                        )
                    )
                }
            }

            if (hasPermission(allowBits, PERM_MANAGE_WEBHOOKS) || hasPermission(allowBits, PERM_MANAGE_CHANNELS)) {
                findings.add(
                    PermissionAuditFinding(
                        id = "ch_overwrite_${channel.id}",
                        severity = AuditSeverity.HIGH,
                        title = "#${channel.name} grants @everyone channel/webhook management",
                        detail = "@everyone has an explicit Manage Channels or Manage Webhooks overwrite in #${channel.name}.",
                        targetChannelId = channel.id,
                        targetChannelName = channel.name
                    )
                )
            }
        }

        val sorted = findings.sortedWith(
            compareBy<PermissionAuditFinding> {
                when (it.severity) {
                    AuditSeverity.HIGH -> 0
                    AuditSeverity.MEDIUM -> 1
                    AuditSeverity.INFO -> 2
                }
            }.thenBy { it.title }
        )

        val highCount = sorted.count { it.severity == AuditSeverity.HIGH }
        val medCount = sorted.count { it.severity == AuditSeverity.MEDIUM }
        val summary = when {
            sorted.isEmpty() -> "No obvious role or channel exposure risks found across ${channels.size} channels and ${roles.size} roles."
            highCount > 0 -> "Found $highCount high-risk and $medCount review item(s) across ${channels.size} channels and ${roles.size} roles."
            medCount > 0 -> "Found $medCount item(s) worth reviewing; no high-risk channel exposures detected."
            else -> "${sorted.size} informational role note(s); no risky channel exposures detected."
        }

        return PermissionAuditReport(
            guildName = guildName,
            totalRoles = roles.size,
            totalChannels = channels.size,
            highRiskCount = highCount,
            mediumRiskCount = medCount,
            findings = sorted,
            summaryLine = summary
        )
    }

    fun formatForAgent(report: PermissionAuditReport): String {
        return buildString {
            append("**Permission & Access Audit (${report.guildName.ifBlank { "Server" }}):** ${report.summaryLine}\n")
            if (report.findings.isEmpty()) {
                append("• All checked roles and sensitive channels look properly scoped.\n")
            } else {
                report.findings.take(12).forEach { f ->
                    append("• [${f.severity.label}] ${f.title}: ${f.detail}\n")
                }
            }
        }
    }
}
