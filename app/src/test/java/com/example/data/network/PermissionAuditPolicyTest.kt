package com.example.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionAuditPolicyTest {

    @Test
    fun `flags dangerous permissions on everyone and unexpected admin roles`() {
        val everyonePerms = (PermissionAuditPolicy.PERM_VIEW_CHANNEL or PermissionAuditPolicy.PERM_MANAGE_WEBHOOKS).toString()
        val guestAdminPerms = PermissionAuditPolicy.PERM_ADMINISTRATOR.toString()
        val adminRolePerms = PermissionAuditPolicy.PERM_ADMINISTRATOR.toString()

        val roles = listOf(
            AuditRoleInput(id = "r-everyone", name = "@everyone", position = 0, permissions = everyonePerms),
            AuditRoleInput(id = "r-guest", name = "Verified Member", position = 1, permissions = guestAdminPerms),
            AuditRoleInput(id = "r-admin", name = "Head Admin", position = 5, permissions = adminRolePerms)
        )

        val report = PermissionAuditPolicy.auditServerAccess(
            guildName = "Nightfall",
            channels = emptyList(),
            roles = roles
        )

        assertTrue(report.findings.any { it.id == "role_everyone_critical" && it.severity == AuditSeverity.HIGH })
        assertTrue(report.findings.any { it.id == "role_admin_r-guest" && it.severity == AuditSeverity.HIGH })
        assertTrue(report.findings.any { it.id == "role_admin_r-admin" && it.severity == AuditSeverity.INFO })
    }

    @Test
    fun `flags sensitive channel exposed to everyone and clears once view deny overwrite exists`() {
        val roles = listOf(
            AuditRoleInput(
                id = "r-everyone",
                name = "@everyone",
                position = 0,
                permissions = (PermissionAuditPolicy.PERM_VIEW_CHANNEL or PermissionAuditPolicy.PERM_SEND_MESSAGES).toString()
            )
        )
        val exposedStaff = AuditChannelInput(id = "c-staff", name = "staff-logs", type = 0, overwrites = emptyList())
        val publicGeneral = AuditChannelInput(id = "c-gen", name = "general", type = 0, overwrites = emptyList())

        val initial = PermissionAuditPolicy.auditServerAccess(
            guildName = "Nightfall",
            channels = listOf(exposedStaff, publicGeneral),
            roles = roles
        )
        val staffFinding = initial.findings.firstOrNull { it.targetChannelId == "c-staff" }
        assertEquals(AuditSeverity.HIGH, staffFinding?.severity)
        assertTrue(staffFinding?.canHideFromEveryone == true)
        assertFalse(initial.findings.any { it.targetChannelId == "c-gen" })

        val lockedStaff = exposedStaff.copy(
            overwrites = listOf(
                AuditOverwriteInput(
                    id = "r-everyone",
                    type = 0,
                    allow = "0",
                    deny = PermissionAuditPolicy.PERM_VIEW_CHANNEL.toString()
                )
            )
        )
        val lockedReport = PermissionAuditPolicy.auditServerAccess(
            guildName = "Nightfall",
            channels = listOf(lockedStaff, publicGeneral),
            roles = roles
        )
        assertFalse(lockedReport.findings.any { it.targetChannelId == "c-staff" })
        assertEquals(0, lockedReport.highRiskCount)
    }

    @Test
    fun `flags channel overwrite granting webhook management to everyone and formats report`() {
        val roles = listOf(
            AuditRoleInput(id = "r-everyone", name = "@everyone", position = 0, permissions = PermissionAuditPolicy.PERM_VIEW_CHANNEL.toString())
        )
        val channel = AuditChannelInput(
            id = "c-hooks",
            name = "bot-commands",
            type = 0,
            overwrites = listOf(
                AuditOverwriteInput(
                    id = "r-everyone",
                    type = 0,
                    allow = PermissionAuditPolicy.PERM_MANAGE_WEBHOOKS.toString(),
                    deny = "0"
                )
            )
        )
        val report = PermissionAuditPolicy.auditServerAccess("Nightfall", listOf(channel), roles)
        assertTrue(report.findings.any { it.id == "ch_overwrite_c-hooks" && it.severity == AuditSeverity.HIGH })
        val formatted = PermissionAuditPolicy.formatForAgent(report)
        assertTrue(formatted.contains("Nightfall"))
        assertTrue(formatted.contains("#bot-commands"))
    }
}
