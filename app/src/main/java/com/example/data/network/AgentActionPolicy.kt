package com.example.data.network

/**
 * Shared action vocabulary for the agent, UI and tests. This class does not
 * insert confirmation gates or change auto-execution behaviour.
 */
object AgentActionPolicy {
    const val MAX_ACTIONS_PER_PLAN = 120

    private val supportedTypes = setOf(
        "save_memory", "create_category", "create_channel", "edit_channel", "rename_channel",
        "restyle_channel", "delete_channel", "delete_category", "create_role", "edit_role", "delete_role",
        "assign_role", "remove_role", "rename_server", "send_message", "generate_image",
        "create_poll", "create_thread", "pin_last_message", "purge_messages", "summarize_channel",
        "create_invite", "timeout_member", "kick_member", "ban_member", "unban_member",
        "set_nickname", "create_webhook", "import_webhooks", "send_webhook", "update_webhook",
        "lock_channel", "unlock_channel", "clone_channel", "send_dm", "react_last_message",
        "audit_server", "create_scheduled_event", "list_scheduled_events", "cancel_scheduled_event",
        "configure_welcome_screen", "create_automod_rule", "list_automod_rules", "delete_automod_rule",
        "server_lockdown", "server_unlockdown", "fetch_audit_log", "set_channel_permission",
        "create_ticket_channel"
    )

    fun normalize(type: String): String = type.trim().lowercase()

    fun isSupported(type: String): Boolean = normalize(type) in supportedTypes

    fun supportedActionTypes(): Set<String> = supportedTypes
}
