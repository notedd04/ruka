package com.example.domain.model

enum class BotRole(val label: String, val badgeHex: Long) {
    MODERATOR("Moderator", 0xFFF23F43),
    CHATBOT("AI Chatbot", 0xFF5865F2),
    GREETER("Welcome Host", 0xFF23A55A),
    UTILITY("Multi-Role", 0xFFF0B232)
}

enum class PresenceType(val label: String, val gatewayCode: Int) {
    PLAYING("Playing", 0),
    STREAMING("Streaming", 1),
    LISTENING("Listening to", 2),
    WATCHING("Watching", 3),
    COMPETING("Competing in", 5)
}

enum class ModTriggerType(val label: String, val placeholder: String) {
    KEYWORD("Blocked Keyword", "badword1, scam-link"),
    INVITE_LINK("Discord Invite Link", "discord.gg"),
    CAPS_FLOOD("Excessive Caps (%)", "75"),
    SPAM("Repeated Burst", "5"),
    REGEX("Regex Pattern", "(?i)free\\s+nitro|airdrop"),
    MASS_MENTION("Mass Mentions", "4"),
    SCAM_LINKS("Phishing / Scam Links", "free-nitro, steam-gift")
}

enum class ModActionType(val label: String) {
    DELETE("Delete Message"),
    WARN("Delete + Warn"),
    TIMEOUT_5M("Timeout 5m"),
    KICK("Kick Member"),
    BAN("Ban Member")
}

enum class SlashResponseMode(val label: String) {
    AI_PROMPT("AI Dynamic Reply"),
    STATIC_EMBED("Static Embed Reply"),
    IMAGE_GEN("AI Image Embed (Pollinations)")
}

data class EmbedFieldDraft(
    val id: Long = System.nanoTime(),
    val name: String = "",
    val value: String = "",
    val inline: Boolean = true
)

data class DiscordEmbedDraft(
    val content: String = "",
    val usernameOverride: String = "",
    val avatarUrlOverride: String = "",
    val tts: Boolean = false,
    val hasEmbed: Boolean = true,
    val title: String = "",
    val url: String = "",
    val description: String = "",
    val colorInt: Int = 0x5865F2,
    val authorName: String = "",
    val authorIconUrl: String = "",
    val thumbnailUrl: String = "",
    val imageUrl: String = "",
    val footerText: String = "",
    val footerIconUrl: String = "",
    val includeTimestamp: Boolean = true,
    val fields: List<EmbedFieldDraft> = emptyList()
)

data class DiscordBotUser(
    val id: String,
    val username: String,
    val discriminator: String,
    val avatarUrl: String?,
    val applicationId: String
)

data class DiscordGuildInfo(
    val id: String,
    val name: String,
    val iconUrl: String?
)

data class DiscordPermissionOverwrite(
    val id: String,
    val type: Int,
    val allow: String = "0",
    val deny: String = "0"
)

data class DiscordChannelInfo(
    val id: String,
    val name: String,
    val type: Int,
    val parentId: String? = null,
    val position: Int = 0,
    val topic: String? = null,
    val permissionOverwrites: List<DiscordPermissionOverwrite> = emptyList(),
    val nsfw: Boolean = false,
    val slowmodeSeconds: Int = 0
)

data class DiscordRoleInfo(
    val id: String,
    val name: String,
    val color: Int,
    val position: Int,
    val permissions: String = "0"
)

data class DiscordScheduledEventInfo(
    val id: String,
    val name: String,
    val description: String = "",
    val scheduledStartTime: String = "",
    val scheduledEndTime: String = "",
    val status: Int = 1,
    val entityType: Int = 2,
    val channelId: String = "",
    val location: String = "",
    val userCount: Int = 0
)

data class DiscordAutoModerationRuleInfo(
    val id: String,
    val name: String,
    val triggerType: Int,
    val enabled: Boolean,
    val keywordCount: Int = 0
)

data class DiscordAuditLogEntry(
    val id: String,
    val actionType: Int,
    val actionLabel: String,
    val targetId: String = "",
    val userId: String = "",
    val reason: String = "",
    val timestampMs: Long = 0L
)

data class DiscordMemberInfo(
    val userId: String,
    val username: String,
    val displayName: String,
    val roleIds: List<String> = emptyList()
)

data class DiscordChannelMessage(
    val id: String,
    val authorName: String,
    val isBot: Boolean,
    val content: String,
    val timestamp: String,
    val authorId: String = "",
    val referenceMessageId: String = "",
    val editedTimestamp: String = "",
    val embedTitles: List<String> = emptyList()
)

data class DiscordWebhookInfo(
    val id: String,
    val name: String,
    val channelId: String,
    val url: String
)

data class DiscordBanInfo(
    val userId: String,
    val username: String,
    val reason: String
)

data class GatewayTelemetry(
    val botId: Long,
    val pingMs: Long? = null,
    val connectedAtMs: Long = System.currentTimeMillis(),
    val eventsHandled: Int = 0,
    val lastEvent: String = "Connecting..."
)

data class SandboxMessage(
    val id: Long = System.nanoTime(),
    val isUser: Boolean,
    val authorName: String,
    val text: String,
    val reasoningText: String = "",
    val providerLabel: String? = null,
    val latencyMs: Long? = null,
    val timestampMs: Long = System.currentTimeMillis()
)

data class ActionExecutionStep(
    val summary: String,
    val success: Boolean,
    val detail: String = "",
    val pendingReview: Boolean = false
)

data class RukaAgentMessage(
    val id: Long = System.nanoTime(),
    val isUser: Boolean,
    val text: String,
    val reasoningText: String = "",
    val steps: List<ActionExecutionStep> = emptyList(),
    val plannedActionsJson: String = "",
    val modelLabel: String? = null,
    val latencyMs: Long? = null,
    val generationStatus: String = "COMPLETE",
    val generationPrompt: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

data class RukaBlueprintPreset(
    val title: String,
    val subtitle: String,
    val badge: String,
    val prompt: String
)

data class RukaQuickPrompt(
    val label: String,
    val prompt: String
)

enum class StudioAiImageMode(val label: String) {
    AUTO("Ruka Chooses"),
    BANNER("16:9 Banner"),
    THUMBNAIL("1:1 Thumb"),
    NONE("No Image")
}

data class GeneratedEmbedOutcome(
    val chatResult: AiChatResultHolder? = null,
    val draft: DiscordEmbedDraft? = null,
    val imageDecision: String = "none",
    val imagePrompt: String = ""
)

data class AiChatResultHolder(
    val success: Boolean,
    val modelUsed: String,
    val latencyMs: Long,
    val errorMessage: String? = null
)

data class StudioPresetEmbed(
    val label: String,
    val category: String,
    val draft: DiscordEmbedDraft
)

data class SlashCommandPreset(
    val commandName: String,
    val description: String,
    val mode: SlashResponseMode,
    val promptOrBody: String
)

val BuiltInRukaQuickPrompts = listOf(
    RukaQuickPrompt("+Channel & Post", "Make a #memes channel and post 3 hilarious memes there"),
    RukaQuickPrompt("Create Webhook", "Create a webhook named Ruka Webhook in #general and save it to Studio"),
    RukaQuickPrompt("Server Audit", "Audit my server structure, channels, topics, and roles, and tell me what could be cleaner"),
    RukaQuickPrompt("Restyle Server", "Restyle all my channels with clean aesthetic names & categories"),
    RukaQuickPrompt("Create Poll", "Create a poll in #general asking what game or event we should do tonight"),
    RukaQuickPrompt("Recap Chat", "Summarize the last 25 messages in #general"),
    RukaQuickPrompt("Lock Channel", "Lock #general temporarily and post a chill heads-up message"),
    RukaQuickPrompt("Unlock Channel", "Unlock #general so everyone can chat again")
)

val BuiltInRukaExplorePrompts = listOf(
    RukaBlueprintPreset(
        title = "Community Welcome Flow",
        subtitle = "Design the first 60 seconds: welcome screen, useful channels, orientation copy and a clear next step.",
        badge = "COMMUNITY",
        prompt = "Inspect my current server and build a complete member welcome flow. Configure the Discord Welcome Screen with a concise description and the best existing channels for rules, announcements and introductions. If the server is not eligible for Welcome Screen, explain the exact requirement and prepare the closest supported alternative."
    ),
    RukaBlueprintPreset(
        title = "Events & Calendar",
        subtitle = "Create native Discord scheduled events, link the right voice room and announce them.",
        badge = "EVENTS",
        prompt = "Help me plan the next community event. Check the server's existing channels and scheduled events first. Ask only for missing essentials such as the date, local time, event type or location; do not invent a date. Once details are available, create the native Discord scheduled event and publish a matching announcement."
    ),
    RukaBlueprintPreset(
        title = "Moderation Policy",
        subtitle = "Set up native AutoMod keyword and mention-spam rules with sensible exceptions and mod alerts.",
        badge = "SAFETY",
        prompt = "Review my current moderation setup and propose a balanced Discord AutoMod policy for scam links, repeated spam and mention raids. Show the exact rules, trigger limits, actions and exclusions first. Do not enable a rule that could block normal conversation without showing me its scope."
    ),
    RukaBlueprintPreset(
        title = "Raid Response",
        subtitle = "Temporarily pause invites and DMs, explain the effect, and keep the response time-limited.",
        badge = "INCIDENT",
        prompt = "Prepare a raid-response plan for this server. Review current structure and recent audit activity, then explain the impact of temporarily disabling new invites and server DMs. Use a 30-minute incident window only after I approve the lockdown."
    ),
    RukaBlueprintPreset(
        title = "Private Support Desk",
        subtitle = "Create a private member support channel with requester and staff access only.",
        badge = "SUPPORT",
        prompt = "Set up a private support ticket channel for the member I name. Confirm the requester can see and write in it, the selected support role can help, and @everyone cannot view it. Add a useful opening message and place it under the support category if one exists."
    ),
    RukaBlueprintPreset(
        title = "Server Change Review",
        subtitle = "Read recent audit-log activity and identify unexpected role, channel or moderation changes.",
        badge = "INTEL",
        prompt = "Review the latest Discord audit log entries for this server. Group activity by actor and action type, call out channel/role/permission changes and moderation actions, and distinguish facts from anything that merely looks unusual. Do not modify the server."
    ),
    RukaBlueprintPreset(
        title = "Permissions Health Check",
        subtitle = "Find risky staff permissions, weak channel boundaries and roles with excessive access.",
        badge = "ACCESS",
        prompt = "Audit server access. Inspect the current roles, identify Administrator or high-impact permissions, point out roles with more access than their purpose suggests, and inspect the channel layout for places where private staff areas may be exposed. Report recommended changes before applying any permission edits."
    ),
    RukaBlueprintPreset(
        title = "Community Engagement Pack",
        subtitle = "Prepare a poll, event announcement, activity thread and recurring content plan.",
        badge = "GROWTH",
        prompt = "Create a community engagement plan using what this server is about. Suggest a small set of recurring activities, prepare one poll and one announcement draft, and identify the best channels for each. Do not post @everyone or @here unless I explicitly ask."
    )
)

val BuiltInStudioPresets = listOf(
    StudioPresetEmbed(
        label = "Rules Card",
        category = "Moderation",
        draft = DiscordEmbedDraft(
            hasEmbed = true,
            title = "Server Guidelines & Etiquette",
            description = "Keep this space welcoming, chill, and respectful for everyone.",
            colorInt = 0x5865F2,
            fields = listOf(
                EmbedFieldDraft(1L, "1. Respect Everyone", "No harassment, slurs, or personal attacks.", false),
                EmbedFieldDraft(2L, "2. Zero Spam or Phishing", "Keep self-promo and sketchy links out.", false),
                EmbedFieldDraft(3L, "3. Right Channel, Right Topic", "Check channel descriptions before posting.", false)
            ),
            footerText = "React with ✅ once you've read the rules",
            includeTimestamp = true
        )
    ),
    StudioPresetEmbed(
        label = "Patch Notes",
        category = "Updates",
        draft = DiscordEmbedDraft(
            content = "@here Fresh update just dropped!",
            hasEmbed = true,
            title = "Update v2.4 — What's New",
            description = "Here is everything we shipped in today's release:",
            colorInt = 0x23A55A,
            fields = listOf(
                EmbedFieldDraft(11L, "✨ New Features", "• Live reaction polls\n• Faster slash commands", true),
                EmbedFieldDraft(12L, "🛠️ Fixes", "• Memory leak squashed\n• Improved mobile sync", true)
            ),
            footerText = "Release Feed • Powered by Ruka",
            includeTimestamp = true
        )
    ),
    StudioPresetEmbed(
        label = "Event / Giveaway",
        category = "Events",
        draft = DiscordEmbedDraft(
            content = "@everyone Community Event Night!",
            hasEmbed = true,
            title = "🎉 Weekend Tournament & Nitro Drop",
            description = "Squad up and hop in voice chat before kickoff!",
            colorInt = 0xEB459E,
            fields = listOf(
                EmbedFieldDraft(21L, "Prize Pool", "1x Discord Nitro + VIP Role", true),
                EmbedFieldDraft(22L, "Format", "Best-of-3 • Open Brackets", true)
            ),
            footerText = "Tap ✅ to lock in your spot",
            includeTimestamp = true
        )
    ),
    StudioPresetEmbed(
        label = "Staff Alert",
        category = "Admin",
        draft = DiscordEmbedDraft(
            hasEmbed = true,
            title = "⚠️ Maintenance Notice",
            description = "Channels may briefly go read-only while bots and roles finish syncing.",
            colorInt = 0xF0B232,
            footerText = "Staff Operations",
            includeTimestamp = true
        )
    )
)

val BuiltInSlashPresets = listOf(
    SlashCommandPreset(
        commandName = "ask",
        description = "Ask Ruka anything in character",
        mode = SlashResponseMode.AI_PROMPT,
        promptOrBody = "Answer {user}'s question in {server} ({channel}) with clarity and personality: {input}"
    ),
    SlashCommandPreset(
        commandName = "roast",
        description = "Playful, friendly roast of a topic or prompt",
        mode = SlashResponseMode.AI_PROMPT,
        promptOrBody = "Give {user} a witty, lighthearted, PG-13 playful roast about: {input}"
    ),
    SlashCommandPreset(
        commandName = "tldr",
        description = "Summarize or explain text pasted by a member",
        mode = SlashResponseMode.AI_PROMPT,
        promptOrBody = "Summarize this concisely in 3 punchy bullet points for {user}: {input}"
    ),
    SlashCommandPreset(
        commandName = "translate",
        description = "Translate a message to English or target language",
        mode = SlashResponseMode.AI_PROMPT,
        promptOrBody = "Translate cleanly and preserve tone (default to English if target language not specified): {input}"
    ),
    SlashCommandPreset(
        commandName = "rules",
        description = "Post a quick reminder of server rules",
        mode = SlashResponseMode.STATIC_EMBED,
        promptOrBody = "Hey {user}! Welcome to **{server}** — remember: 1) Be chill & respectful, 2) No spam/scam links, 3) Keep topics in the right channels."
    ),
    SlashCommandPreset(
        commandName = "imagine",
        description = "Generate a free Pollinations AI image embed in Discord",
        mode = SlashResponseMode.IMAGE_GEN,
        promptOrBody = "High-detail vibrant digital artwork of: {input}"
    ),
    SlashCommandPreset(
        commandName = "meme",
        description = "Generate a funny meme image embed via Pollinations",
        mode = SlashResponseMode.IMAGE_GEN,
        promptOrBody = "Funny expressive internet meme illustration with bold visual humor about: {input}"
    )
)

object AutoModRuleEvaluator {
    private val scamDomains = listOf(
        "steamcommunity-free", "dlscord", "discrod", "discord-nitro",
        "free-nitro", "nitro-gift", "airdrop-claim", "earn-robux"
    )

    fun findTriggeredRule(
        rules: List<com.example.data.local.ModRuleEntity>,
        content: String,
        recentMessageCountInWindow: Int = 1
    ): com.example.data.local.ModRuleEntity? {
        val lower = content.lowercase()
        for (rule in rules) {
            if (!rule.isEnabled) continue
            when (runCatching { ModTriggerType.valueOf(rule.triggerType) }.getOrNull()) {
                ModTriggerType.KEYWORD -> {
                    val terms = rule.pattern.split(",").map { it.trim().lowercase() }.filter { it.isNotBlank() }
                    if (terms.any { lower.contains(it) }) return rule
                }
                ModTriggerType.INVITE_LINK -> {
                    if (lower.contains("discord.gg/") || lower.contains("discord.com/invite/")) return rule
                }
                ModTriggerType.CAPS_FLOOD -> {
                    val letters = content.filter { it.isLetter() }
                    if (letters.length >= 8) {
                        val upperPct = (letters.count { it.isUpperCase() } * 100) / letters.length
                        val threshold = rule.pattern.toIntOrNull() ?: 75
                        if (upperPct >= threshold) return rule
                    }
                }
                ModTriggerType.SPAM -> {
                    val limit = rule.pattern.toIntOrNull() ?: 5
                    if (recentMessageCountInWindow >= limit) return rule
                }
                ModTriggerType.REGEX -> {
                    if (rule.pattern.isNotBlank()) {
                        val matched = runCatching { Regex(rule.pattern).containsMatchIn(content) }.getOrDefault(false)
                        if (matched) return rule
                    }
                }
                ModTriggerType.MASS_MENTION -> {
                    val limit = rule.pattern.toIntOrNull()?.coerceAtLeast(2) ?: 4
                    val mentionCount = Regex("<@!?\\d+>|@everyone|@here").findAll(content).count()
                    if (mentionCount >= limit) return rule
                }
                ModTriggerType.SCAM_LINKS -> {
                    val customTerms = rule.pattern.split(",").map { it.trim().lowercase() }.filter { it.isNotBlank() }
                    val terms = (scamDomains + customTerms).distinct()
                    if (terms.any { lower.contains(it) }) return rule
                }
                null -> Unit
            }
        }
        return null
    }
}

val BuiltInRukaBlueprints = listOf(
    RukaBlueprintPreset(
        title = "Gaming Clan (18 Channels)",
        subtitle = "Lobby, LFG, Tournaments, Memes, Clips, and 4 Voice Lounges",
        badge = "MEGA",
        prompt = "Build a complete gaming community server with 4 categories (INFO, COMMUNITY, GAMING & LFG, VOICE LOBBIES), 18 well-organized text & voice channels including #announcements, #rules, #general, #memes, #clips, #looking-for-group, and post a hype welcome embed in #announcements."
    ),
    RukaBlueprintPreset(
        title = "Creator & Art Studio",
        subtitle = "Showcase, WIPs, Commissions, Feedback, and Fan Lounge",
        badge = "AESTHETIC",
        prompt = "Create an aesthetic Creator & Art Studio server layout with categories using clean dividers, channels for #showcase, #work-in-progress, #commissions, #resources, #chill-chat, #memes, plus matching pastel roles (Creator, Patron, Artist, Supporter)."
    ),
    RukaBlueprintPreset(
        title = "Dev & Startup Hub",
        subtitle = "Changelogs, Bug Reports, Showcase Forum, AI Lab, Support",
        badge = "TECH",
        prompt = "Set up a developer & startup Discord server with categories for HQ, ENGINEERING, COMMUNITY, and VOICE, including #changelog, #bug-reports, #feature-ideas, #show-your-work, #ai-playground, #off-topic, and color-coded Core Team, Contributor, and Beta Tester roles."
    ),
    RukaBlueprintPreset(
        title = "Chill Friends & Memes",
        subtitle = "Memes, Late-Night VC, Polls, Music, and Chaos",
        badge = "CHILL",
        prompt = "Make a super chill friends hangout server with #general, #memes, #cursed-images, #music-requests, #polls, a Late Night VC voice channel, and post 3 hilarious memes into #memes right after creating it plus a poll in #polls."
    )
)
