package com.example.data.network

fun main() {
    val roles = listOf(
        AuditRoleInput("e", "@everyone", 0, (PermissionAuditPolicy.PERM_VIEW_CHANNEL or PermissionAuditPolicy.PERM_MENTION_EVERYONE).toString()),
        AuditRoleInput("m", "Member", 1, PermissionAuditPolicy.PERM_ADMINISTRATOR.toString()),
        AuditRoleInput("a", "Admin", 4, PermissionAuditPolicy.PERM_ADMINISTRATOR.toString())
    )
    val exposed = AuditChannelInput("c-mod", "mod-chat", 0, emptyList())
    val report = PermissionAuditPolicy.auditServerAccess("RukaHQ", listOf(exposed), roles)
    check(report.highRiskCount >= 2)
    check(report.findings.any { it.targetChannelId == "c-mod" && it.canHideFromEveryone })
    check(report.findings.any { it.id == "role_admin_m" && it.severity == AuditSeverity.HIGH })
    check(report.findings.any { it.id == "role_everyone_mention" && it.severity == AuditSeverity.MEDIUM })

    val locked = exposed.copy(
        overwrites = listOf(
            AuditOverwriteInput("e", 0, "0", PermissionAuditPolicy.PERM_VIEW_CHANNEL.toString())
        )
    )
    val lockedReport = PermissionAuditPolicy.auditServerAccess("RukaHQ", listOf(locked), roles)
    check(lockedReport.findings.none { it.targetChannelId == "c-mod" })
    check(PermissionAuditPolicy.formatForAgent(report).contains("Permission & Access Audit"))

    println("Permission audit policy runtime assertions passed")
}
