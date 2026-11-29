package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoAwesomeMosaic
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.RukaTab
import com.example.ui.RukaViewModel
import com.example.ui.components.RukaBannerToast
import com.example.ui.components.RukaTopHeader
import com.example.ui.screens.BotInspectorScreen
import com.example.ui.screens.BotsScreen
import com.example.ui.screens.LogsScreen
import com.example.ui.screens.OperationsDashboardScreen
import com.example.ui.screens.RukaAgentScreen
import com.example.ui.screens.RukaLoungeScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.theme.DiscordBlurple
import com.example.ui.theme.DiscordCanvas
import com.example.ui.theme.DiscordObsidian
import com.example.ui.theme.DiscordTextMuted
import com.example.ui.theme.DiscordTextPrimary
import com.example.ui.theme.RukaTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RukaTheme {
                RukaAppShell()
            }
        }
    }
}

@Composable
fun RukaAppShell(
    viewModel: RukaViewModel = viewModel()
) {
    val context = LocalContext.current
    val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
    val showLogsOverlay by viewModel.showLogsOverlay.collectAsStateWithLifecycle()
    val bots by viewModel.bots.collectAsStateWithLifecycle()
    val providerKeys by viewModel.providerKeys.collectAsStateWithLifecycle()
    val personas by viewModel.personas.collectAsStateWithLifecycle()
    val webhooks by viewModel.webhooks.collectAsStateWithLifecycle()
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val rukaMessages by viewModel.rukaMessages.collectAsStateWithLifecycle()
    val awarenessEvents by viewModel.awarenessEvents.collectAsStateWithLifecycle()
    val awarenessDiagnostics by viewModel.awarenessDiagnostics.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val snapshots by viewModel.snapshots.collectAsStateWithLifecycle()
    val scheduledPosts by viewModel.scheduledPosts.collectAsStateWithLifecycle()
    val activeGatewayIds by viewModel.activeGatewayBotIds.collectAsStateWithLifecycle()
    val gatewayTelemetry by viewModel.gatewayTelemetry.collectAsStateWithLifecycle()
    val agentState by viewModel.rukaAgentState.collectAsStateWithLifecycle()
    val studioState by viewModel.studioState.collectAsStateWithLifecycle()
    val inspectorState by viewModel.inspectorState.collectAsStateWithLifecycle()
    val banner by viewModel.bannerMessage.collectAsStateWithLifecycle()
    val pingingKeyIds by viewModel.pingingKeyIds.collectAsStateWithLifecycle()
    val personaSamplePreview by viewModel.personaSamplePreview.collectAsStateWithLifecycle()
    val liveModelsByProvider by viewModel.liveModelsByProvider.collectAsStateWithLifecycle()

    LaunchedEffect(banner) {
        if (banner != null) {
            delay(4200)
            viewModel.dismissBanner()
        }
    }

    val selectedBot = bots.firstOrNull { it.id == inspectorState.selectedBotId }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp

        when {
            selectedBot != null -> {
                val modRules by viewModel.observeModRules(selectedBot.id)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val slashCommands by viewModel.observeSlashCommands(selectedBot.id)
                    .collectAsStateWithLifecycle(initialValue = emptyList())

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing.exclude(WindowInsets.ime))
                        .consumeWindowInsets(WindowInsets.safeDrawing.exclude(WindowInsets.ime))
                        .imePadding()
                ) {
                    BotInspectorScreen(
                        bot = selectedBot,
                        isLive = activeGatewayIds.contains(selectedBot.id) || selectedBot.isOnline,
                        inspectorState = inspectorState,
                        providerKeys = providerKeys,
                        personas = personas,
                        modRules = modRules,
                        slashCommands = slashCommands,
                        inviteAdminUrl = viewModel.buildBotInviteUrl(selectedBot, admin = true),
                        inviteStandardUrl = viewModel.buildBotInviteUrl(selectedBot, admin = false),
                        onBack = { viewModel.closeBotDetail() },
                        onVerify = { viewModel.verifyExistingBot(selectedBot.id) },
                        onToggleLive = { viewModel.toggleBotGateway(context, selectedBot) },
                        onSelectGuild = { guild -> viewModel.selectBotGuild(selectedBot, guild) },
                        onUpdateBot = { updated -> viewModel.updateBotSettings(updated) },
                        onRotateToken = { newToken -> viewModel.rotateBotToken(selectedBot, newToken) },
                        onRefreshServer = { viewModel.verifyExistingBot(selectedBot.id) },
                        onQuickCreateChannel = { name, typeInt, parentId ->
                            viewModel.quickCreateChannel(selectedBot, name, typeInt, parentId)
                        },
                        onQuickDeleteChannel = { channelId ->
                            viewModel.quickDeleteChannel(selectedBot, channelId)
                        },
                        onQuickCreateRole = { name, colorInt ->
                            viewModel.quickCreateRole(selectedBot, name, colorInt)
                        },
                        onDeleteBot = { viewModel.deleteBot(selectedBot.id) },
                        onAddModRule = { name, trigger, pattern, action, reason ->
                            viewModel.addModRule(selectedBot.id, name, trigger, pattern, action, reason)
                        },
                        onAddStarterModPack = { viewModel.addStarterModPack(selectedBot.id) },
                        onToggleModRule = { rule -> viewModel.toggleModRule(rule) },
                        onDeleteModRule = { id -> viewModel.deleteModRule(id) },
                        onAddSlashCommand = { name, desc, mode, body, syncNow ->
                            viewModel.addAndOptionallySyncSlashCommand(selectedBot, name, desc, mode, body, syncNow)
                        },
                        onSyncSlashCommand = { cmd -> viewModel.syncExistingSlashCommand(selectedBot, cmd) },
                        onSyncAllSlashCommands = { viewModel.syncAllSlashCommands(selectedBot) },
                        onDeleteSlashCommand = { id -> viewModel.deleteSlashCommand(id) },
                        onFetchModelsForKey = viewModel::fetchModelsForKeyId,
                        liveModelsByProvider = liveModelsByProvider,
                        onSendSandbox = { msg -> viewModel.sendSandboxPrompt(selectedBot, msg) },
                        onClearSandbox = { viewModel.clearSandbox() },
                        onUpdateChannelDetails = { chId, name, topic, slowmode ->
                            viewModel.updateChannelDetails(selectedBot, chId, name, topic, slowmode)
                        },
                        onSetChannelLock = { chId, lock ->
                            viewModel.setChannelLock(selectedBot, chId, lock)
                        },
                        onCloneChannel = { ch -> viewModel.cloneChannel(selectedBot, ch) },
                        onSendQuickChannelMessage = { chId, msg ->
                            viewModel.sendQuickChannelMessage(selectedBot, chId, msg)
                        },
                        onSearchMembers = { q -> viewModel.searchGuildMembers(selectedBot, q) },
                        onToggleMemberRole = { member, roleId ->
                            viewModel.toggleMemberRole(selectedBot, member, roleId)
                        },
                        onTimeoutMember = { member, mins ->
                            viewModel.timeoutGuildMember(selectedBot, member, mins)
                        },
                        telemetry = gatewayTelemetry[selectedBot.id],
                        onFetchChannelFeed = { chId ->
                            viewModel.fetchChannelFeed(selectedBot, chId)
                        },
                        onPurgeChannelRecent = { chId, count ->
                            viewModel.purgeChannelRecent(selectedBot, chId, count)
                        },
                        onCreateOrImportChannelWebhook = { chId, chName, openStudio ->
                            viewModel.createOrImportChannelWebhook(selectedBot, chId, chName, openStudio)
                        },
                        onKickMember = { member ->
                            viewModel.kickGuildMember(selectedBot, member)
                        },
                        onBanMember = { member ->
                            viewModel.banGuildMember(selectedBot, member)
                        },
                        onSetMemberNickname = { member, nick ->
                            viewModel.setGuildMemberNickname(selectedBot, member, nick)
                        },
                        onFetchGuildBans = {
                            viewModel.fetchGuildBans(selectedBot)
                        },
                        onUnbanMember = { userId ->
                            viewModel.unbanGuildMember(selectedBot, userId)
                        },
                        onHideChannelFromEveryone = { chId ->
                            viewModel.hideChannelFromEveryone(selectedBot, chId, hide = true)
                        },
                        onFetchAuditLogs = {
                            viewModel.fetchGuildAuditLogs(selectedBot)
                        },
                        onFetchScheduledEvents = {
                            viewModel.fetchGuildScheduledEvents(selectedBot)
                        },
                        onCancelScheduledEvent = { eventId ->
                            viewModel.cancelGuildScheduledEvent(selectedBot, eventId)
                        }
                    )

                    RukaBannerToast(
                        banner = banner,
                        onDismiss = { viewModel.dismissBanner() },
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }
            }

            showLogsOverlay -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing.exclude(WindowInsets.ime))
                        .consumeWindowInsets(WindowInsets.safeDrawing.exclude(WindowInsets.ime))
                        .imePadding()
                ) {
                    LogsScreen(
                        logs = logs,
                        scheduledPosts = scheduledPosts,
                        templates = templates,
                        onBack = { viewModel.closeLogsOverlay() },
                        onCloneLogToStudio = viewModel::loadLogPayloadIntoStudio,
                        onClearLogs = viewModel::clearLogs,
                        onSendScheduledNow = viewModel::sendScheduledPostNow,
                        onDeleteScheduledPost = viewModel::deleteScheduledPost,
                        onLoadTemplate = viewModel::loadTemplateIntoStudio,
                        onDeleteTemplate = viewModel::deleteTemplate,
                        onDelayScheduledPost = viewModel::delayScheduledPost,
                        onRetryScheduledPost = viewModel::retryScheduledPost,
                        onSeedStarterTemplates = viewModel::seedStarterTemplates
                    )

                    RukaBannerToast(
                        banner = banner,
                        onDismiss = { viewModel.dismissBanner() },
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }
            }

            else -> {
                Scaffold(
                    containerColor = DiscordCanvas,
                    contentWindowInsets = WindowInsets.safeDrawing.exclude(WindowInsets.ime),
                    bottomBar = {
                        if (!useRail) {
                            NavigationBar(
                                containerColor = DiscordObsidian,
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                RukaTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { viewModel.selectTab(tab) },
                                        icon = {
                                            Icon(
                                                imageVector = tabIcon(tab, selected),
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = { Text(tab.label, maxLines = 1) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = Color.White,
                                            selectedTextColor = DiscordTextPrimary,
                                            indicatorColor = DiscordBlurple,
                                            unselectedIconColor = DiscordTextMuted,
                                            unselectedTextColor = DiscordTextMuted
                                        ),
                                        modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .consumeWindowInsets(innerPadding)
                            .imePadding()
                    ) {
                        if (useRail) {
                            NavigationRail(
                                containerColor = DiscordObsidian,
                                modifier = Modifier.fillMaxHeight()
                            ) {
                                RukaTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { viewModel.selectTab(tab) },
                                        icon = {
                                            Icon(
                                                imageVector = tabIcon(tab, selected),
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = { Text(tab.label) },
                                        colors = NavigationRailItemDefaults.colors(
                                            selectedIconColor = Color.White,
                                            selectedTextColor = DiscordTextPrimary,
                                            indicatorColor = DiscordBlurple,
                                            unselectedIconColor = DiscordTextMuted,
                                            unselectedTextColor = DiscordTextMuted
                                        ),
                                        modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = 1040.dp)
                            ) {
                                val headerTitle = when (currentTab) {
                                    RukaTab.HOME -> "Operations"
                                    RukaTab.RUKA -> "Ruka"
                                    RukaTab.BOTS -> "Bot Fleet"
                                    RukaTab.STUDIO -> "Embed Studio"
                                    RukaTab.LOUNGE -> "Ruka Lounge"
                                    RukaTab.VAULT -> "AI Vault"
                                }
                                RukaTopHeader(
                                    title = headerTitle,
                                    onlineBotCount = activeGatewayIds.size,
                                    onOpenLogs = { viewModel.openLogsOverlay() }
                                )

                                Box(modifier = Modifier.weight(1f)) {
                                    when (currentTab) {
                                        RukaTab.HOME -> OperationsDashboardScreen(
                                            bots = bots,
                                            providerKeys = providerKeys,
                                            logs = logs,
                                            scheduledPosts = scheduledPosts,
                                            activeGatewayIds = activeGatewayIds,
                                            gatewayTelemetry = gatewayTelemetry,
                                            onOpenAgent = { viewModel.selectTab(RukaTab.RUKA) },
                                            onOpenBots = { viewModel.selectTab(RukaTab.BOTS) },
                                            onOpenStudio = { viewModel.selectTab(RukaTab.STUDIO) },
                                            onOpenVault = { viewModel.selectTab(RukaTab.VAULT) },
                                            onOpenLogs = { viewModel.openLogsOverlay() },
                                            onOpenBot = { viewModel.openBotDetail(it) },
                                            onToggleBot = { viewModel.toggleBotGateway(context, it) },
                                            onStartAll = { viewModel.startAllBots(context) },
                                            onStopAll = { viewModel.stopAllBots(context) },
                                        )
                                        RukaTab.RUKA -> {
                                            val activeAgentBot = bots.firstOrNull { it.id == agentState.selectedBotId } ?: bots.firstOrNull()
                                            val agentBotOnline = activeAgentBot != null &&
                                                (activeGatewayIds.contains(activeAgentBot.id) || activeAgentBot.isOnline)
                                            RukaAgentScreen(
                                                agentState = agentState,
                                                messages = rukaMessages,
                                                awarenessEvents = awarenessEvents,
                                                bots = bots,
                                                providerKeys = providerKeys,
                                                personas = personas,
                                                memories = memories,
                                                snapshots = snapshots,
                                                liveChannels = inspectorState.allChannels,
                                                liveRoles = inspectorState.roles,
                                                liveModelsByProvider = liveModelsByProvider,
                                                onSelectBot = viewModel::selectAgentBot,
                                                onSelectKey = viewModel::selectAgentKey,
                                                onSelectModel = viewModel::selectAgentModel,
                                                onFetchModelsForKey = viewModel::fetchModelsForKeyId,
                                                onSelectPersona = viewModel::selectAgentPersona,
                                                onToggleAutoExecute = viewModel::setAgentAutoExecute,
                                                onSetReasoningEffort = viewModel::setAgentReasoningEffort,
                                                onSendCommand = viewModel::sendRukaAgentCommand,
                                                onClearChat = viewModel::clearAgentChat,
                                                onSaveMemory = viewModel::saveRukaMemory,
                                                onToggleMemoryPin = viewModel::toggleMemoryPin,
                                                onDeleteMemory = viewModel::deleteMemory,
                                                onRefreshServerMap = viewModel::loadActiveAgentServerStructure,
                                                onCaptureSnapshot = viewModel::captureServerSnapshot,
                                                onRestoreSnapshot = viewModel::restoreServerSnapshot,
                                                onDeleteSnapshot = viewModel::deleteSnapshot,
                                                onGoToBots = { viewModel.selectTab(RukaTab.BOTS) },
                                                onGoToVault = { viewModel.selectTab(RukaTab.VAULT) },
                                                onStopGeneration = viewModel::stopRukaAgentGeneration,
                                                onRegenerateLast = viewModel::regenerateLastRukaReply,
                                                onContinueInterrupted = viewModel::continueInterruptedRukaMessage,
                                                onUseImageInStudio = { url -> viewModel.pushImageUrlToStudio(url, isThumbnail = false) },
                                                onExecutePlannedActions = viewModel::executePlannedRukaMessage,
                                                awarenessDiagnostics = awarenessDiagnostics,
                                                isGatewayOnline = agentBotOnline,
                                                onRunAwarenessCheck = viewModel::runAwarenessCoverageCheck
                                            )
                                        }
                                        RukaTab.BOTS -> BotsScreen(
                                            bots = bots,
                                            providerKeys = providerKeys,
                                            personas = personas,
                                            activeGatewayIds = activeGatewayIds,
                                            onOpenBot = { id -> viewModel.openBotDetail(id) },
                                            onToggleGateway = { bot -> viewModel.toggleBotGateway(context, bot) },
                                            onCreateBot = { name, token, role, presenceType, presenceText, keyId, modelId, personaId, verify ->
                                                viewModel.saveOrVerifyBot(
                                                    existingBot = null,
                                                    name = name,
                                                    rawToken = token,
                                                    role = role,
                                                    presenceType = presenceType,
                                                    presenceText = presenceText,
                                                    providerKeyId = keyId,
                                                    modelId = modelId,
                                                    personaId = personaId,
                                                    verifyFirst = verify
                                                )
                                            },
                                            onGoToVault = { viewModel.selectTab(RukaTab.VAULT) },
                                            liveModelsByProvider = liveModelsByProvider,
                                            onFetchModelsForKey = viewModel::fetchModelsForKeyId,
                                            onDuplicateBot = viewModel::duplicateBot,
                                            onBuildInviteUrl = { bot -> viewModel.buildBotInviteUrl(bot, admin = true) },
                                            gatewayTelemetry = gatewayTelemetry
                                        )
                                        RukaTab.STUDIO -> StudioScreen(
                                            studioState = studioState,
                                            webhooks = webhooks,
                                            bots = bots,
                                            channels = inspectorState.channels,
                                            providerKeys = providerKeys,
                                            personas = personas,
                                            onDestinationModeChange = viewModel::setDestinationMode,
                                            onSelectWebhook = viewModel::selectWebhook,
                                            onSaveWebhook = viewModel::saveWebhook,
                                            onDeleteWebhook = viewModel::deleteWebhook,
                                            onSelectBot = viewModel::selectStudioBot,
                                            onSelectChannel = viewModel::selectStudioChannel,
                                            onUpdateDraft = viewModel::updateDraft,
                                            onAddField = viewModel::addEmbedField,
                                            onUpdateField = viewModel::updateEmbedField,
                                            onRemoveField = viewModel::removeEmbedField,
                                            onAiGenerate = viewModel::generateAiEmbedWithRuka,
                                            onGeneratePollinationsImage = viewModel::generateStudioPollinationsImage,
                                            onSaveTemplate = viewModel::saveCurrentDraftAsTemplate,
                                            onImportJson = viewModel::importEmbedJson,
                                            onExportJson = viewModel::exportCurrentDiscordPayloadJson,
                                            onClearDraft = viewModel::clearStudioDraft,
                                            onMultiBroadcast = viewModel::broadcastToMultipleWebhooks,
                                            onSchedulePost = viewModel::scheduleStudioPost,
                                            onOpenQueue = viewModel::openLogsOverlay,
                                            onDispatch = viewModel::dispatchStudioMessage,
                                            roles = inspectorState.roles,
                                            liveModelsByProvider = liveModelsByProvider,
                                            onTogglePinAfterSend = viewModel::setPinAfterSend,
                                            onFetchModelsForKey = viewModel::fetchModelsForKeyId,
                                            onUpdateWebhook = viewModel::updateWebhook,
                                            onTestWebhook = viewModel::testWebhookConnection,
                                            onGenerateAvatar = viewModel::generatePollinationsAvatar,
                                            onCreateChannelWebhook = { bot, ch ->
                                                viewModel.createOrImportChannelWebhook(bot, ch.id, ch.name, openStudioAfter = false)
                                            },
                                            onMoveField = viewModel::moveEmbedField,
                                            onDuplicateDraft = viewModel::duplicateStudioDraft,
                                            onGoToVault = { viewModel.selectTab(RukaTab.VAULT) }
                                        )
                                        RukaTab.LOUNGE -> RukaLoungeScreen(
                                            lastRukaReply = rukaMessages.lastOrNull { !it.isUser }?.text.orEmpty(),
                                            isRukaWorking = agentState.isWorking,
                                            onSendToRuka = { prompt ->
                                                viewModel.selectTab(RukaTab.RUKA)
                                                viewModel.sendRukaAgentCommand(prompt)
                                            }
                                        )
                                        RukaTab.VAULT -> VaultScreen(
                                            providerKeys = providerKeys,
                                            personas = personas,
                                            pingingKeyIds = pingingKeyIds,
                                            personaSamplePreview = personaSamplePreview,
                                            liveModelsByProvider = liveModelsByProvider,
                                            onSaveKey = viewModel::saveProviderKey,
                                            onToggleFallback = viewModel::toggleFallbackKey,
                                            onFetchModels = viewModel::fetchModelsForProvider,
                                            onPingKey = viewModel::pingProviderKey,
                                            onDeleteKey = viewModel::deleteProviderKey,
                                            onSavePersona = viewModel::savePersona,
                                            onTestPersonaSample = viewModel::testPersonaSample,
                                            onDeletePersona = viewModel::deleteCustomPersona,
                                            onPingAllKeys = viewModel::pingAllProviderKeys,
                                            onUpdateKeyModel = viewModel::updateProviderKeyModel,
                                            onFetchModelsForKey = viewModel::fetchModelsForKeyId
                                        )
                                    }
                                }
                            }

                            RukaBannerToast(
                                banner = banner,
                                onDismiss = { viewModel.dismissBanner() },
                                modifier = Modifier.align(Alignment.TopCenter)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun tabIcon(tab: RukaTab, selected: Boolean) = when (tab) {
    RukaTab.HOME -> if (selected) Icons.Rounded.Home else Icons.Outlined.Home
    RukaTab.RUKA -> if (selected) Icons.Rounded.AutoAwesome else Icons.Outlined.AutoAwesome
    RukaTab.BOTS -> if (selected) Icons.Rounded.SmartToy else Icons.Outlined.SmartToy
    RukaTab.STUDIO -> if (selected) Icons.Rounded.AutoAwesomeMosaic else Icons.Outlined.AutoAwesomeMosaic
    RukaTab.LOUNGE -> if (selected) Icons.Rounded.Headphones else Icons.Outlined.Headphones
    RukaTab.VAULT -> if (selected) Icons.Rounded.Key else Icons.Outlined.Key
}
