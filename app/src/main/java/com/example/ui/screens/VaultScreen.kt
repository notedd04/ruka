package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.AiProviderKeyEntity
import com.example.data.local.PersonaEntity
import com.example.data.network.ChatModelCompatibilityPolicy
import com.example.domain.model.AiModelOption
import com.example.domain.model.AiProviderType
import com.example.domain.model.ModelPriceTier
import com.example.ui.components.ModelSelectorSheet
import com.example.ui.components.ProviderBadgeChip
import com.example.ui.components.RukaField
import com.example.ui.components.StatusPill
import com.example.ui.theme.DiscordBlurple
import com.example.ui.theme.DiscordCyan
import com.example.ui.theme.DiscordDanger
import com.example.ui.theme.DiscordOnline
import com.example.ui.theme.DiscordRail
import com.example.ui.theme.DiscordSurface
import com.example.ui.theme.DiscordTextMuted
import com.example.ui.theme.DiscordTextPrimary
import com.example.ui.theme.DiscordTextSecondary
import com.example.ui.theme.EmbedPresetColors
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VaultScreen(
    providerKeys: List<AiProviderKeyEntity>,
    personas: List<PersonaEntity>,
    pingingKeyIds: Set<Long>,
    personaSamplePreview: Pair<Long, String>?,
    liveModelsByProvider: Map<String, List<AiModelOption>>,
    onSaveKey: (
        existing: AiProviderKeyEntity?,
        provider: AiProviderType,
        label: String,
        rawKey: String,
        baseUrl: String,
        defaultModel: String,
        isFallback: Boolean
    ) -> Unit,
    onToggleFallback: (AiProviderKeyEntity) -> Unit,
    onFetchModels: (AiProviderType, String, String, Long?, (List<AiModelOption>, String?) -> Unit) -> Unit,
    onPingKey: (AiProviderKeyEntity) -> Unit,
    onDeleteKey: (Long) -> Unit,
    onSavePersona: (PersonaEntity) -> Unit,
    onTestPersonaSample: (PersonaEntity, Long?) -> Unit,
    onDeletePersona: (Long) -> Unit,
    onPingAllKeys: () -> Unit = {},
    onUpdateKeyModel: (AiProviderKeyEntity, String) -> Unit = { _, _ -> },
    onFetchModelsForKey: (Long, (List<AiModelOption>, String?) -> Unit) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    var mode by remember { mutableIntStateOf(0) }
    var filterProvider by remember { mutableStateOf<AiProviderType?>(null) }
    var vaultSearch by remember { mutableStateOf("") }
    var vaultTierFilter by remember { mutableStateOf("ALL") } // ALL, FREE, PAID
    var editingKey by remember { mutableStateOf<AiProviderKeyEntity?>(null) }
    var showKeySheet by remember { mutableStateOf(false) }
    var preselectedProvider by remember { mutableStateOf(AiProviderType.OPENROUTER) }
    var switchModelKey by remember { mutableStateOf<AiProviderKeyEntity?>(null) }
    var selectedPersonaSampleKeyId by remember(providerKeys) {
        mutableStateOf(providerKeys.firstOrNull { !it.isFallback }?.id ?: providerKeys.firstOrNull()?.id)
    }

    var editingPersona by remember { mutableStateOf<PersonaEntity?>(null) }
    var showPersonaSheet by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            SegmentedButton(
                selected = mode == 0,
                onClick = { mode = 0 },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
                label = { Text("12 AI Providers (${providerKeys.size})") },
                modifier = Modifier.testTag("vault_providers_tab")
            )
            SegmentedButton(
                selected = mode == 1,
                onClick = { mode = 1 },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
                label = { Text("Personalities (${personas.size})") },
                modifier = Modifier.testTag("vault_personas_tab")
            )
        }

        if (mode == 0) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                editingKey = null
                                preselectedProvider = filterProvider ?: AiProviderType.OPENROUTER
                                showKeySheet = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("add_provider_key_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Add Provider Key")
                        }
                        if (providerKeys.isNotEmpty()) {
                            OutlinedButton(
                                onClick = onPingAllKeys,
                                enabled = pingingKeyIds.isEmpty(),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("ping_all_keys_button")
                            ) {
                                Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Test All")
                            }
                        }
                    }
                }

                if (providerKeys.isNotEmpty()) {
                    item {
                        val primaries = providerKeys.filter { !it.isFallback }
                        val backups = providerKeys.filter { it.isFallback }
                        Surface(
                            color = DiscordSurface,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Rounded.Shield, contentDescription = null, tint = DiscordCyan, modifier = Modifier.size(18.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Failover Routing Pool", style = MaterialTheme.typography.labelLarge, color = DiscordTextPrimary)
                                    Text(
                                        text = if (backups.isEmpty()) "${primaries.size} primary key(s) • Tap shield on any key to enable backup failover"
                                        else "${primaries.size} primary -> ${backups.joinToString(" -> ") { it.label }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DiscordTextMuted,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    RukaField(
                        value = vaultSearch,
                        onValueChange = { vaultSearch = it },
                        label = "",
                        placeholder = "Search saved keys, providers, or models...",
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = DiscordTextMuted) },
                        trailingIcon = {
                            if (vaultSearch.isNotEmpty()) {
                                IconButton(onClick = { vaultSearch = "" }) {
                                    Icon(Icons.Rounded.Clear, contentDescription = "Clear search", tint = DiscordTextMuted)
                                }
                            }
                        },
                        modifier = Modifier.testTag("vault_search_input")
                    )
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "ALL" to "All Keys",
                            "FREE" to "Retrieved Free",
                            "PAID" to "Retrieved Paid"
                        ).forEach { (tierKey, tierLabel) ->
                            FilterChip(
                                selected = vaultTierFilter == tierKey,
                                onClick = { vaultTierFilter = tierKey },
                                label = { Text(tierLabel) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = if (tierKey == "FREE") DiscordOnline else DiscordBlurple,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }
                }

                val filteredProviders = AiProviderType.entries.filter { p ->
                    val cachedForProv = liveModelsByProvider[p.name].orEmpty()
                    val searchOk = vaultSearch.isBlank() ||
                        p.displayName.contains(vaultSearch, ignoreCase = true) ||
                        cachedForProv.any { it.id.contains(vaultSearch, ignoreCase = true) }
                    searchOk
                }

                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = filterProvider == null,
                                onClick = { filterProvider = null },
                                label = { Text("All (${filteredProviders.size})") }
                            )
                        }
                        items(filteredProviders) { p ->
                            val count = providerKeys.count { it.providerType == p.name }
                            FilterChip(
                                selected = filterProvider == p,
                                onClick = { filterProvider = if (filterProvider == p) null else p },
                                label = {
                                    Text(if (count > 0) "${p.displayName} ($count)" else p.displayName)
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(p.accentColorHex).copy(alpha = 0.25f)
                                )
                            )
                        }
                    }
                }

                val q = vaultSearch.trim()
                val shownKeys = providerKeys.filter { k ->
                    val prov = runCatching { AiProviderType.valueOf(k.providerType) }.getOrDefault(AiProviderType.OPENROUTER)
                    val meta = liveModelsByProvider[prov.name].orEmpty().firstOrNull { it.id.equals(k.defaultModel, ignoreCase = true) }
                    val providerOk = filterProvider == null || k.providerType == filterProvider?.name
                    val tierOk = when (vaultTierFilter) {
                        "FREE" -> meta?.priceTier == ModelPriceTier.FREE
                        "PAID" -> meta?.priceTier == ModelPriceTier.PAID
                        else -> true
                    }
                    val searchOk = q.isBlank() ||
                        k.label.contains(q, ignoreCase = true) ||
                        k.defaultModel.contains(q, ignoreCase = true) ||
                        prov.displayName.contains(q, ignoreCase = true)
                    providerOk && tierOk && searchOk
                }

                if (shownKeys.isEmpty()) {
                    item {
                        Surface(
                            color = DiscordSurface,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(DiscordBlurple.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Key, contentDescription = null, tint = DiscordBlurple, modifier = Modifier.size(28.dp))
                                }
                                Spacer(Modifier.height(10.dp))
                                Text("Encrypted Multi-Provider Vault", style = MaterialTheme.typography.titleMedium, color = DiscordTextPrimary)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Add your OpenRouter, OpenAI, Claude, Gemini, Groq, Mistral, DeepSeek, xAI, Together, Fireworks, Perplexity, or Custom URL keys.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DiscordTextSecondary
                                )
                            }
                        }
                    }
                } else {
                    items(shownKeys, key = { it.id }) { keyItem ->
                        val providerEnum = runCatching { AiProviderType.valueOf(keyItem.providerType) }
                            .getOrDefault(AiProviderType.OPENROUTER)
                        val isPinging = pingingKeyIds.contains(keyItem.id)

                        Surface(
                            color = DiscordSurface,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ProviderBadgeChip(providerEnum)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = keyItem.label,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = DiscordTextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${providerEnum.displayName} • ${keyItem.keyPreview}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = DiscordTextMuted
                                        )
                                    }
                                    if (keyItem.isFallback) {
                                        StatusPill(label = "FAILOVER", color = DiscordCyan)
                                    }
                                    keyItem.lastVerifiedOk?.let { ok ->
                                        StatusPill(
                                            label = if (ok) "${keyItem.lastPingMs ?: 0}ms" else "ERR",
                                            color = if (ok) DiscordOnline else DiscordDanger
                                        )
                                    }
                                }

                                val cachedList = liveModelsByProvider[providerEnum.name].orEmpty()
                                val modelMeta = cachedList.firstOrNull { it.id.equals(keyItem.defaultModel, ignoreCase = true) }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Model: ${keyItem.defaultModel.ifBlank { "Auto / Pick from live API" }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DiscordTextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (cachedList.isNotEmpty()) {
                                        StatusPill(label = "${cachedList.size} cached", color = DiscordTextMuted)
                                    }
                                }
                                if (modelMeta != null) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        when (modelMeta.priceTier) {
                                            ModelPriceTier.FREE -> StatusPill(label = modelMeta.priceLabel.ifBlank { "FREE" }, color = DiscordOnline)
                                            ModelPriceTier.PAID -> StatusPill(label = modelMeta.priceLabel.ifBlank { "PAID" }, color = DiscordBlurple)
                                            ModelPriceTier.UNKNOWN -> Unit
                                        }
                                        if (modelMeta.contextWindow.isNotBlank()) {
                                            StatusPill(label = "${modelMeta.contextWindow} ctx", color = DiscordTextSecondary)
                                        }
                                        if (modelMeta.supportsReasoning) {
                                            StatusPill(label = "Reasoning", color = DiscordCyan)
                                        }
                                        if (modelMeta.supportsVision) {
                                            StatusPill(label = "Vision", color = DiscordBlurple)
                                        }
                                        if (modelMeta.supportsTools) {
                                            StatusPill(label = "Tools", color = DiscordOnline)
                                        }
                                    }
                                }

                                if (keyItem.lastVerifiedOk == false && !keyItem.lastError.isNullOrBlank()) {
                                    Text(
                                        text = keyItem.lastError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DiscordDanger,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedButton(
                                        onClick = { onPingKey(keyItem) },
                                        enabled = !isPinging,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        if (isPinging) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        } else {
                                            Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                                        }
                                        Spacer(Modifier.width(4.dp))
                                        Text("Ping")
                                    }
                                    OutlinedButton(
                                        onClick = { switchModelKey = keyItem },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Rounded.SwapHoriz, contentDescription = "Switch default model", modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Model")
                                    }
                                    IconButton(onClick = { onToggleFallback(keyItem) }) {
                                        Icon(
                                            Icons.Rounded.Shield,
                                            contentDescription = "Toggle failover backup",
                                            tint = if (keyItem.isFallback) DiscordCyan else DiscordTextMuted
                                        )
                                    }
                                    IconButton(onClick = {
                                        editingKey = keyItem
                                        preselectedProvider = providerEnum
                                        showKeySheet = true
                                    }) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Edit key", tint = DiscordTextSecondary)
                                    }
                                    IconButton(onClick = { onDeleteKey(keyItem.id) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete key", tint = DiscordDanger)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Button(
                        onClick = {
                            editingPersona = null
                            showPersonaSheet = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("create_persona_button")
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Create Custom Personality")
                    }
                }

                if (providerKeys.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Sample Testing Key", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(providerKeys, key = { it.id }) { k ->
                                    FilterChip(
                                        selected = selectedPersonaSampleKeyId == k.id,
                                        onClick = { selectedPersonaSampleKeyId = k.id },
                                        label = { Text(k.label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = DiscordBlurple,
                                            selectedLabelColor = Color.White
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                items(personas, key = { it.id }) { persona ->
                    val accent = Color(persona.accentColorHex)
                    Surface(
                        color = DiscordSurface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(accent)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = persona.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = DiscordTextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                if (persona.isBuiltIn) {
                                    StatusPill(label = "PRESET", color = DiscordBlurple)
                                }
                                IconButton(onClick = { onTestPersonaSample(persona, selectedPersonaSampleKeyId) }) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Test persona sample", tint = DiscordOnline)
                                }
                                IconButton(onClick = {
                                    editingPersona = persona
                                    showPersonaSheet = true
                                }) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit persona", tint = DiscordTextSecondary)
                                }
                                if (!persona.isBuiltIn) {
                                    IconButton(onClick = { onDeletePersona(persona.id) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete persona", tint = DiscordDanger)
                                    }
                                }
                            }
                            Text(
                                text = persona.tagline,
                                style = MaterialTheme.typography.bodySmall,
                                color = DiscordTextSecondary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TraitBar("Warmth", persona.warmth, DiscordOnline, Modifier.weight(1f))
                                TraitBar("Humor", persona.humor, DiscordBlurple, Modifier.weight(1f))
                                TraitBar("Strict", persona.strictness, DiscordDanger, Modifier.weight(1f))
                            }
                            if (personaSamplePreview?.first == persona.id) {
                                Surface(color = DiscordRail, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "\"${personaSamplePreview.second}\"",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DiscordCyan,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showKeySheet) {
        ProviderKeySheet(
            existing = editingKey,
            initialProvider = preselectedProvider,
            liveModelsByProvider = liveModelsByProvider,
            onDismiss = { showKeySheet = false },
            onFetchModels = onFetchModels,
            onSave = { provider, label, rawKey, baseUrl, model, isFallback ->
                onSaveKey(editingKey, provider, label, rawKey, baseUrl, model, isFallback)
                showKeySheet = false
            }
        )
    }

    if (showPersonaSheet) {
        PersonaEditorSheet(
            existing = editingPersona,
            onDismiss = { showPersonaSheet = false },
            onSave = { persona ->
                onSavePersona(persona)
                showPersonaSheet = false
            }
        )
    }

    switchModelKey?.let { keyItem ->
        val providerEnum = runCatching { AiProviderType.valueOf(keyItem.providerType) }
            .getOrDefault(AiProviderType.OPENROUTER)
        ModelSelectorSheet(
            title = "${keyItem.label} Default Model",
            provider = providerEnum,
            initialModels = liveModelsByProvider[providerEnum.name].orEmpty(),
            selectedModelId = keyItem.defaultModel,
            onSelectModel = { picked -> onUpdateKeyModel(keyItem, picked) },
            onFetchLive = { cb -> onFetchModelsForKey(keyItem.id, cb) },
            onDismiss = { switchModelKey = null }
        )
    }
}

@Composable
private fun TraitBar(label: String, value: Float, color: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = "$label ${(value * 100).roundToInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = DiscordTextMuted
        )
        LinearProgressIndicator(
            progress = { value.coerceIn(0f, 1f) },
            color = color,
            trackColor = DiscordRail,
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(999.dp))
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ProviderKeySheet(
    existing: AiProviderKeyEntity?,
    initialProvider: AiProviderType,
    liveModelsByProvider: Map<String, List<AiModelOption>>,
    onDismiss: () -> Unit,
    onFetchModels: (AiProviderType, String, String, Long?, (List<AiModelOption>, String?) -> Unit) -> Unit,
    onSave: (AiProviderType, String, String, String, String, Boolean) -> Unit
) {
    var provider by remember {
        mutableStateOf(
            existing?.let { runCatching { AiProviderType.valueOf(it.providerType) }.getOrNull() }
                ?: initialProvider
        )
    }
    var providerSearch by remember { mutableStateOf("") }

    var label by remember { mutableStateOf(existing?.label ?: "${provider.displayName} Key") }
    var rawKey by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf(existing?.baseUrl ?: provider.defaultBaseUrl) }
    var model by remember { mutableStateOf(existing?.defaultModel.orEmpty()) }
    var isFallback by remember { mutableStateOf(existing?.isFallback ?: false) }
    var discoveredModels by remember(provider, liveModelsByProvider[provider.name]) {
        mutableStateOf(liveModelsByProvider[provider.name].orEmpty())
    }
    var fetchError by remember(provider) { mutableStateOf<String?>(null) }
    var isFetchingModels by remember(provider) { mutableStateOf(false) }
    var showModelCatalogSheet by remember { mutableStateOf(false) }

    LaunchedEffect(provider) {
        if (discoveredModels.isEmpty() && (provider.supportsPublicCatalog || existing != null)) {
            isFetchingModels = true
            fetchError = null
            onFetchModels(provider, baseUrl, rawKey, existing?.id) { list, err ->
                if (list.isNotEmpty()) {
                    discoveredModels = list
                    if (model.isBlank()) {
                        model = ChatModelCompatibilityPolicy.pickPreferredDefaultModel(provider, list)?.id
                            ?: list.first().id
                    }
                }
                fetchError = err
                isFetchingModels = false
            }
        }
    }

    val visibleProviders = remember(providerSearch) {
        val q = providerSearch.trim()
        AiProviderType.entries.filter { p ->
            q.isBlank() ||
                p.displayName.contains(q, ignoreCase = true) ||
                p.badge.contains(q, ignoreCase = true)
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DiscordSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                if (existing == null) "Add AI Provider Key" else "Edit ${existing.label}",
                style = MaterialTheme.typography.titleLarge,
                color = DiscordTextPrimary
            )

            RukaField(
                value = providerSearch,
                onValueChange = { providerSearch = it },
                label = "",
                placeholder = "Search provider (OpenRouter, Groq, Gemini...)",
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = DiscordTextMuted) },
                trailingIcon = {
                    if (providerSearch.isNotEmpty()) {
                        IconButton(onClick = { providerSearch = "" }) {
                            Icon(Icons.Rounded.Clear, contentDescription = "Clear", tint = DiscordTextMuted)
                        }
                    }
                }
            )

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                visibleProviders.forEach { p ->
                    FilterChip(
                        selected = provider == p,
                        onClick = {
                            provider = p
                            if (existing == null) {
                                label = "${p.displayName} Key"
                                baseUrl = p.defaultBaseUrl
                                val cached = liveModelsByProvider[p.name].orEmpty()
                                model = ChatModelCompatibilityPolicy.pickPreferredDefaultModel(p, cached)?.id
                                    ?: cached.firstOrNull()?.id.orEmpty()
                            }
                        },
                        label = { Text(p.displayName) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(p.accentColorHex).copy(alpha = 0.28f),
                            selectedLabelColor = DiscordTextPrimary
                        )
                    )
                }
            }

            RukaField(value = label, onValueChange = { label = it }, label = "Key Label")
            RukaField(
                value = rawKey,
                onValueChange = { rawKey = it },
                label = if (existing == null) "API Key" else "New API Key (leave blank to keep existing)",
                placeholder = provider.keyHint,
                visualTransformation = PasswordVisualTransformation()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                RukaField(
                    value = model,
                    onValueChange = { model = it },
                    label = "Default Model ID",
                    placeholder = "Fetch Live or Browse to choose",
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = { showModelCatalogSheet = true },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Browse")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        isFetchingModels -> "Retrieving live models..."
                        discoveredModels.isNotEmpty() -> "Live Models (${discoveredModels.size})"
                        else -> "Live Models (enter key & Fetch Live)"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = DiscordTextSecondary
                )
                TextButton(
                    onClick = {
                        isFetchingModels = true
                        fetchError = null
                        onFetchModels(provider, baseUrl, rawKey, existing?.id) { list, err ->
                            if (list.isNotEmpty()) {
                                discoveredModels = list
                                if (model.isBlank()) {
                                    model = ChatModelCompatibilityPolicy.pickPreferredDefaultModel(provider, list)?.id
                                        ?: list.first().id
                                }
                            }
                            fetchError = err
                            isFetchingModels = false
                        }
                    },
                    enabled = !isFetchingModels
                ) {
                    if (isFetchingModels) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text("Fetch Live")
                }
            }
            if (!fetchError.isNullOrBlank()) {
                Text(
                    text = fetchError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = DiscordDanger
                )
            }
            if (discoveredModels.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    discoveredModels.take(12).forEach { m ->
                        val isSelected = model == m.id
                        Surface(
                            color = if (isSelected) DiscordBlurple.copy(alpha = 0.28f) else DiscordRail,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.clickable { model = m.id }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = m.displayName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) DiscordTextPrimary else DiscordTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                when (m.priceTier) {
                                    ModelPriceTier.FREE -> Text("FREE", style = MaterialTheme.typography.labelSmall, color = DiscordOnline)
                                    ModelPriceTier.PAID -> Text(
                                        text = m.priceLabel.ifBlank { "PAID" },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DiscordCyan
                                    )
                                    ModelPriceTier.UNKNOWN -> Unit
                                }
                            }
                        }
                    }
                }
            }
            RukaField(value = baseUrl, onValueChange = { baseUrl = it }, label = "Endpoint URL")

            Surface(color = DiscordRail, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Failover Backup", style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary)
                        Text("Automatically retry with this key if a primary provider fails", style = MaterialTheme.typography.bodySmall, color = DiscordTextMuted)
                    }
                    Switch(checked = isFallback, onCheckedChange = { isFallback = it })
                }
            }

            Button(
                onClick = { onSave(provider, label, rawKey, baseUrl, model, isFallback) },
                colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text("Save to Encrypted Vault")
            }

            Spacer(Modifier.height(14.dp))
        }
    }

    if (showModelCatalogSheet) {
        ModelSelectorSheet(
            title = "${provider.displayName} Models",
            provider = provider,
            initialModels = discoveredModels,
            selectedModelId = model,
            onSelectModel = { model = it },
            onFetchLive = { cb ->
                onFetchModels(provider, baseUrl, rawKey, existing?.id) { list, err ->
                    if (list.isNotEmpty()) discoveredModels = list
                    cb(list, err)
                }
            },
            onDismiss = { showModelCatalogSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PersonaEditorSheet(
    existing: PersonaEntity?,
    onDismiss: () -> Unit,
    onSave: (PersonaEntity) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var tagline by remember { mutableStateOf(existing?.tagline ?: "") }
    var systemPrompt by remember { mutableStateOf(existing?.systemPrompt ?: "") }
    var warmth by remember { mutableFloatStateOf(existing?.warmth ?: 0.7f) }
    var humor by remember { mutableFloatStateOf(existing?.humor ?: 0.6f) }
    var strictness by remember { mutableFloatStateOf(existing?.strictness ?: 0.3f) }
    var temperature by remember { mutableFloatStateOf(existing?.temperature ?: 0.75f) }
    var memoryTurns by remember { mutableIntStateOf(existing?.memoryTurns ?: 8) }
    var accentHex by remember { mutableLongStateOf(existing?.accentColorHex ?: 0xFF5865F2) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DiscordSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                if (existing == null) "New Bot Personality" else "Tune ${existing.name}",
                style = MaterialTheme.typography.titleLarge,
                color = DiscordTextPrimary
            )

            Text("Quick Archetype Fill", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
            val archetypes = listOf(
                Triple("Chill Architect", "Warm, sharp server builder", "Speak like a chill, confident Discord architect who builds clean setups without sounding robotic."),
                Triple("Chaos Gremlin", "Unhinged humor, zero filter", "Be chaotic, witty, playful, and punchy while keeping things fun for a Discord friends server."),
                Triple("Strict Enforcer", "Zero-tolerance moderator", "Speak concisely, enforce rules clearly and fairly, and keep server announcements crisp."),
                Triple("Hype Host", "High-energy event MC", "Bring tournament MC energy, hype up events, celebrate winners, and rally community voice chats."),
                Triple("Cyber Ops", "Minimalist technical co-pilot", "Respond like a sharp systems operator: concise, accurate, structured, and always actionable.")
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(archetypes) { (aName, aTag, aPrompt) ->
                    FilterChip(
                        selected = name == aName,
                        onClick = {
                            name = aName
                            tagline = aTag
                            systemPrompt = aPrompt
                        },
                        label = { Text(aName) }
                    )
                }
            }

            RukaField(value = name, onValueChange = { name = it }, label = "Persona Name")
            RukaField(value = tagline, onValueChange = { tagline = it }, label = "Short Tagline")
            RukaField(
                value = systemPrompt,
                onValueChange = { systemPrompt = it },
                label = "Core Personality Prompt",
                singleLine = false,
                minLines = 3
            )

            Text("Accent Color", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                EmbedPresetColors.forEach { rgb ->
                    val argb = 0xFF000000L or rgb.toLong()
                    val selected = accentHex == argb
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(if (selected) 2.5.dp else 0.dp, Color.White, CircleShape)
                            .clickable { accentHex = argb }
                    )
                }
            }

            Text("Warmth (${(warmth * 100).roundToInt()}%)", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
            Slider(value = warmth, onValueChange = { warmth = it })

            Text("Humor & Wit (${(humor * 100).roundToInt()}%)", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
            Slider(value = humor, onValueChange = { humor = it })

            Text("Moderation Strictness (${(strictness * 100).roundToInt()}%)", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
            Slider(value = strictness, onValueChange = { strictness = it })

            Text("Creativity / Temp (${"%.2f".format(temperature)})", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
            Slider(value = temperature, onValueChange = { temperature = it }, valueRange = 0.1f..1.3f)

            Text("Context Memory ($memoryTurns turns)", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
            Slider(value = memoryTurns.toFloat(), onValueChange = { memoryTurns = it.roundToInt() }, valueRange = 2f..20f)

            Button(
                onClick = {
                    val saved = (existing ?: PersonaEntity(name = "", tagline = "", systemPrompt = "")).copy(
                        name = name.trim().ifBlank { "Custom Persona" },
                        tagline = tagline.trim().ifBlank { "Custom Discord bot personality" },
                        systemPrompt = systemPrompt.trim().ifBlank { "Be helpful, expressive, and natural." },
                        warmth = warmth,
                        humor = humor,
                        strictness = strictness,
                        temperature = temperature,
                        memoryTurns = memoryTurns,
                        accentColorHex = accentHex
                    )
                    onSave(saved)
                },
                colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text("Save Personality")
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}
