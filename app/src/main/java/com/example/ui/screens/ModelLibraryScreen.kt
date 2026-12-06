package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.ModelTraining
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.CatalogModel
import com.example.ai.ModelCapability
import com.example.ai.ProviderHealth
import com.example.ai.ProviderId
import com.example.data.local.ModelCollectionEntity
import com.example.ui.components.AioStudioIcon
import com.example.ui.components.EmptyStudioState
import com.example.ui.components.ErrorBanner
import com.example.ui.components.FreeTierBadge
import com.example.ui.components.ProviderBadge
import com.example.ui.components.ProviderEmblemIcon
import com.example.ui.components.SegmentedPillRow
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioGradientStyle
import com.example.ui.components.StudioIconKind
import com.example.ui.components.VibrantStudioHeroBanner
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ModelLibraryScreen(
    catalog: List<CatalogModel>,
    providerHealth: List<ProviderHealth>,
    collections: List<ModelCollectionEntity>,
    isRefreshing: Boolean,
    catalogError: String?,
    onRefreshCatalog: () -> Unit,
    onUseModelInChat: (CatalogModel) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onCreateCollection: (name: String, desc: String) -> Unit,
    onAddModelToCollection: (ModelCollectionEntity, String) -> Unit,
    onOpenProviderSetup: (ProviderId) -> Unit = {},
    selectedModelId: String = "gemini-3.8-flash",
    selectedProviderId: ProviderId = ProviderId.GEMINI,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableIntStateOf(0) } // 0: Free Pool, 1: All, 2: Collections
    var searchQuery by remember { mutableStateOf("") }
    var showFilters by remember { mutableStateOf(false) }
    var selectedProviderFilter by remember { mutableStateOf<ProviderId?>(null) }
    var selectedCapFilter by remember { mutableStateOf<ModelCapability?>(null) }
    var assignTargetModel by remember { mutableStateOf<CatalogModel?>(null) }
    var showNewCollectionDialog by remember { mutableStateOf(false) }
    var newColName by remember { mutableStateOf("") }
    var newColDesc by remember { mutableStateOf("") }
    var compareIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showCompareSheet by remember { mutableStateOf(false) }

    val favoriteIds = remember(collections) {
        collections.firstOrNull { it.id == "col_favorites" }
            ?.modelIdsCsv?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()
            ?: emptySet()
    }

    val filteredModels = remember(catalog, activeTab, searchQuery, selectedProviderFilter, selectedCapFilter) {
        catalog.filter { m ->
            (activeTab != 0 || m.isFree) &&
                (selectedProviderFilter == null || m.providerId == selectedProviderFilter) &&
                (selectedCapFilter == null || selectedCapFilter in m.capabilities) &&
                (searchQuery.isBlank() || m.displayName.contains(searchQuery, true) ||
                    m.id.contains(searchQuery, true) || m.description.contains(searchQuery, true))
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            SegmentedPillRow(
                items = listOf(
                    "free" to "Free (${catalog.count { it.isFree }})",
                    "all" to "All (${catalog.size})",
                    "collections" to "Collections"
                ),
                selectedIndex = activeTab,
                onSelect = { activeTab = it },
                testTagPrefix = "models_tab"
            )

            if (catalogError != null) {
                ErrorBanner(
                    message = catalogError,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            when (activeTab) {
                0, 1 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 92.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item {
                            val activeModelObj = catalog.firstOrNull {
                                it.id == selectedModelId && it.providerId == selectedProviderId
                            }
                            VibrantStudioHeroBanner(
                                title = "AI Model Library",
                                subtitle = "Active: ${activeModelObj?.displayName ?: selectedModelId} · ${catalog.count { it.isFree }} free models across Gemini, Pollinations & connected providers.",
                                badge = "ACTIVE · ${selectedProviderId.displayName.uppercase()}",
                                studioIconKind = StudioIconKind.MODELS,
                                style = StudioGradientStyle.AURORA
                            )
                        }
                        item {
                            val tokens = LocalAioVisualTokens.current
                            val sortedHealth = remember(providerHealth) {
                                providerHealth
                                    .filter { it.providerId != ProviderId.CUSTOM }
                                    .sortedWith(
                                        compareByDescending<ProviderHealth> { it.providerId == ProviderId.GEMINI }
                                            .thenByDescending { it.providerId == ProviderId.POLLINATIONS }
                                            .thenByDescending { it.providerId == ProviderId.OPENROUTER }
                                            .thenByDescending { it.configured }
                                    )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                sortedHealth.forEach { ph ->
                                    Surface(
                                        color = if (ph.configured) tokens.glowPrimary.copy(alpha = 0.20f)
                                        else tokens.glassSurfaceElevated,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                        border = androidx.compose.foundation.BorderStroke(
                                            1.dp,
                                            if (ph.configured) tokens.glowPrimary.copy(alpha = 0.62f)
                                            else tokens.glassBorderTop
                                        ),
                                        shape = RoundedCornerShape(18.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(18.dp))
                                            .clickable { onOpenProviderSetup(ph.providerId) }
                                            .testTag("provider_setup_pill_${ph.providerId.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            ProviderEmblemIcon(
                                                providerId = ph.providerId.id,
                                                tint = if (ph.configured) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                accent = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Column {
                                                Text(
                                                    text = ph.providerId.displayName,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = if (ph.configured) "Connected · Setup" else "Tap to Setup",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (ph.configured) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = {
                                        Text(
                                            text = "Search models...",
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                                    trailingIcon = if (searchQuery.isNotEmpty()) {
                                        {
                                            IconButton(onClick = { searchQuery = "" }) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Close,
                                                    contentDescription = "Clear search"
                                                )
                                            }
                                        }
                                    } else null,
                                    singleLine = true,
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("models_search_input")
                                )
                                val filterTokens = LocalAioVisualTokens.current
                                Surface(
                                    color = if (showFilters || selectedProviderFilter != null || selectedCapFilter != null) {
                                        filterTokens.glowPrimary.copy(alpha = 0.24f)
                                    } else {
                                        filterTokens.glassSurfaceElevated
                                    },
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, filterTokens.glassBorderTop),
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    IconButton(
                                        onClick = { showFilters = !showFilters },
                                        modifier = Modifier.testTag("models_toggle_filters_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.FilterList,
                                            contentDescription = "Toggle model filters",
                                            tint = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                                Surface(
                                    color = filterTokens.glassSurfaceElevated,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, filterTokens.glassBorderTop),
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    IconButton(
                                        onClick = onRefreshCatalog,
                                        enabled = !isRefreshing,
                                        modifier = Modifier.testTag("models_refresh_button")
                                    ) {
                                        if (isRefreshing) {
                                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                        } else {
                                            Icon(
                                                imageVector = Icons.Outlined.Refresh,
                                                contentDescription = stringResource(R.string.cd_refresh_catalog),
                                                tint = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Collapsible Filters & Provider Diagnostics Drawer
                        item {
                            AnimatedVisibility(
                                visible = showFilters,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically()
                            ) {
                                StudioCard {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text("Provider", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                        Row(
                                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            FilterChip(
                                                selected = selectedProviderFilter == null,
                                                onClick = { selectedProviderFilter = null },
                                                label = { Text("All") }
                                            )
                                            ProviderId.entries.filter { it != ProviderId.CUSTOM }.forEach { pid ->
                                                FilterChip(
                                                    selected = selectedProviderFilter == pid,
                                                    onClick = {
                                                        selectedProviderFilter = if (selectedProviderFilter == pid) null else pid
                                                    },
                                                    label = { Text(pid.id.uppercase()) }
                                                )
                                            }
                                        }

                                        Text("Capability", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                        Row(
                                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            listOf(
                                                ModelCapability.REASONING,
                                                ModelCapability.CODING,
                                                ModelCapability.VISION,
                                                ModelCapability.SEARCH_GROUNDING,
                                                ModelCapability.IMAGE_GEN,
                                                ModelCapability.LIVE_VOICE
                                            ).forEach { cap ->
                                                FilterChip(
                                                    selected = selectedCapFilter == cap,
                                                    onClick = {
                                                        selectedCapFilter = if (selectedCapFilter == cap) null else cap
                                                    },
                                                    label = { Text(cap.label) }
                                                )
                                            }
                                        }

                                        Text("Provider Diagnostics (Tap to Setup)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                        Row(
                                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            providerHealth.forEach { ph ->
                                                Surface(
                                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .clickable { onOpenProviderSetup(ph.providerId) }
                                                ) {
                                                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                                        Text(ph.providerId.displayName, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                                        Text(
                                                            text = ph.statusMessage,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                            if (filteredModels.isEmpty()) {
                            item {
                                EmptyStudioState(
                                    icon = Icons.Outlined.ModelTraining,
                                    title = "No Matching Models",
                                    subtitle = "Clear filters or tap Refresh to query Gemini, Pollinations, and OpenRouter (:free).",
                                    actionLabel = "Refresh Live Catalog",
                                    onAction = onRefreshCatalog
                                )
                            }
                        }

                        items(filteredModels, key = { "${it.providerId.id}:${it.id}" }) { model ->
                            val isFav = model.id in favoriteIds
                            val isInCompare = model.id in compareIds
                            val isActiveModel = model.id == selectedModelId && model.providerId == selectedProviderId
                            val tokens = LocalAioVisualTokens.current
                            StudioCard(highlighted = isActiveModel || isInCompare) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        ProviderBadge(model.providerId)
                                        FreeTierBadge(model.isFree, model.pricingSummary)
                                        if (isActiveModel) {
                                            Surface(
                                                color = tokens.glowPrimary.copy(alpha = 0.22f),
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = "ACTIVE",
                                                    fontFamily = JetBrainsMonoFamily,
                                                    fontSize = 10.sp,
                                                    color = tokens.highlightRim,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Spacer(Modifier.weight(1f))
                                        IconButton(onClick = { onToggleFavorite(model.id) }) {
                                            Icon(
                                                imageVector = if (isFav) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                                                contentDescription = "Favorite model",
                                                tint = if (isFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    Text(model.displayName, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "${model.id} · ${model.contextLength / 1000}k context",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = model.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Button(
                                            onClick = { onUseModelInChat(model) },
                                            shape = RoundedCornerShape(999.dp),
                                            modifier = Modifier.testTag("use_model_chat_${model.id.replace('/', '_')}")
                                        ) {
                                            Text("Use in Chat", maxLines = 1, softWrap = false)
                                        }
                                        OutlinedButton(
                                            onClick = { assignTargetModel = model },
                                            shape = RoundedCornerShape(999.dp)
                                        ) {
                                            Icon(Icons.Outlined.CollectionsBookmark, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Collect", maxLines = 1, softWrap = false)
                                        }
                                        AssistChip(
                                            onClick = {
                                                compareIds = if (isInCompare) compareIds - model.id else compareIds + model.id
                                            },
                                            label = {
                                                Text(
                                                    text = if (isInCompare) "Pinned ✓" else "+ Specs",
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item {
                            Button(
                                onClick = { showNewCollectionDialog = true },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.testTag("create_collection_button")
                            ) {
                                Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("New Collection")
                            }
                        }
                        items(collections, key = { it.id }) { col ->
                            val ids = col.modelIdsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                            StudioCard {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(col.name, style = MaterialTheme.typography.titleMedium)
                                    Text(col.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (ids.isEmpty()) {
                                        Text("No models assigned yet.", style = MaterialTheme.typography.labelSmall)
                                    } else {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            ids.forEach { mid ->
                                                val modelObj = catalog.firstOrNull { it.id == mid }
                                                AssistChip(
                                                    onClick = { if (modelObj != null) onUseModelInChat(modelObj) },
                                                    label = { Text(modelObj?.displayName ?: mid) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating Specs Comparison Pill when models are pinned
        if (compareIds.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(999.dp),
                tonalElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 20.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable { showCompareSheet = true }
                    .testTag("models_open_specs_sheet_btn")
            ) {
                Text(
                    text = "Compare ${compareIds.size} Model Specs →",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                )
            }
        }
    }

    if (showCompareSheet) {
        val compared = remember(catalog, compareIds) {
            catalog.filter { it.id in compareIds }
        }
        ModalBottomSheet(
            onDismissRequest = { showCompareSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            com.example.ui.components.SyncSheetSystemBars(isDark = com.example.ui.theme.LocalAioVisualTokens.current.isDark)
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .heightIn(max = 460.dp),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Specs Comparison", style = MaterialTheme.typography.headlineSmall, fontFamily = SpaceGroteskFamily)
                        TextButton(onClick = { compareIds = emptySet(); showCompareSheet = false }) { Text("Clear") }
                    }
                }
                items(compared, key = { "${it.providerId.id}:${it.id}" }) { m ->
                    StudioCard {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ProviderBadge(m.providerId)
                                FreeTierBadge(m.isFree, m.pricingSummary)
                            }
                            Text(m.displayName, style = MaterialTheme.typography.titleSmall)
                            Text("Context Window: ${m.contextLength} tokens", style = MaterialTheme.typography.bodySmall)
                            Text("Pricing: ${m.pricingSummary}", style = MaterialTheme.typography.bodySmall)
                            Text("Capabilities: ${m.capabilities.joinToString { it.label }}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }

    assignTargetModel?.let { target ->
        AlertDialog(
            onDismissRequest = { assignTargetModel = null },
            title = { Text("Add ${target.displayName} to Collection") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    collections.forEach { col ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onAddModelToCollection(col, target.id)
                                    assignTargetModel = null
                                }
                        ) {
                            Text(
                                text = col.name,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { assignTargetModel = null }) { Text("Close") }
            }
        )
    }

    if (showNewCollectionDialog) {
        AlertDialog(
            onDismissRequest = { showNewCollectionDialog = false },
            title = { Text("New Model Collection") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newColName,
                        onValueChange = { newColName = it },
                        label = { Text("Collection Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newColDesc,
                        onValueChange = { newColDesc = it },
                        label = { Text("Description") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onCreateCollection(newColName, newColDesc)
                    newColName = ""
                    newColDesc = ""
                    showNewCollectionDialog = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewCollectionDialog = false }) { Text("Cancel") }
            }
        )
    }
}
