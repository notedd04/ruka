package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.AiModelOption
import com.example.domain.model.AiProviderType
import com.example.domain.model.ModelPriceTier
import com.example.ui.theme.DiscordBlurple
import com.example.ui.theme.DiscordCyan
import com.example.ui.theme.DiscordDanger
import com.example.ui.theme.DiscordOnline
import com.example.ui.theme.DiscordRail
import com.example.ui.theme.DiscordSurface
import com.example.ui.theme.DiscordTextMuted
import com.example.ui.theme.DiscordTextPrimary
import com.example.ui.theme.DiscordTextSecondary

enum class ModelCategoryFilter(val label: String) {
    ALL("All"),
    FREE("Free"),
    PAID("Paid"),
    REASONING("Reasoning"),
    VISION("Vision"),
    TOOLS("Tools")
}

enum class ModelSortMode(val label: String) {
    SMART("Smart"),
    FREE_FIRST("Free First"),
    CONTEXT("Max Context"),
    ALPHA("A-Z")
}

private fun parseContextTokens(label: String): Int {
    val clean = label.trim().uppercase()
    if (clean.isBlank()) return 0
    return when {
        clean.endsWith("M") -> ((clean.removeSuffix("M").toDoubleOrNull() ?: 0.0) * 1_000_000).toInt()
        clean.endsWith("K") -> ((clean.removeSuffix("K").toDoubleOrNull() ?: 0.0) * 1_000).toInt()
        else -> clean.toIntOrNull() ?: 0
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelSelectorSheet(
    title: String,
    provider: AiProviderType,
    initialModels: List<AiModelOption>,
    selectedModelId: String,
    onSelectModel: (String) -> Unit,
    onFetchLive: ((List<AiModelOption>, String?) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(ModelCategoryFilter.ALL) }
    var sortMode by remember { mutableStateOf(ModelSortMode.SMART) }
    var liveModels by remember(provider, initialModels) { mutableStateOf(initialModels) }
    var isFetching by remember(provider) { mutableStateOf(initialModels.isEmpty()) }
    var fetchError by remember(provider) { mutableStateOf<String?>(null) }

    fun triggerLiveFetch() {
        isFetching = true
        fetchError = null
        onFetchLive { fetched, err ->
            if (fetched.isNotEmpty()) {
                liveModels = fetched
            }
            fetchError = err
            isFetching = false
        }
    }

    LaunchedEffect(provider, initialModels.isEmpty()) {
        if (initialModels.isEmpty()) {
            triggerLiveFetch()
        }
    }

    val freeCount = remember(liveModels) { liveModels.count { it.priceTier == ModelPriceTier.FREE } }
    val paidCount = remember(liveModels) { liveModels.count { it.priceTier == ModelPriceTier.PAID } }
    val reasoningCount = remember(liveModels) { liveModels.count { it.supportsReasoning } }
    val visionCount = remember(liveModels) { liveModels.count { it.supportsVision } }
    val toolsCount = remember(liveModels) { liveModels.count { it.supportsTools } }

    val availableFilters = remember(liveModels) {
        buildList {
            add(ModelCategoryFilter.ALL to liveModels.size)
            if (freeCount > 0) add(ModelCategoryFilter.FREE to freeCount)
            if (paidCount > 0) add(ModelCategoryFilter.PAID to paidCount)
            if (reasoningCount > 0) add(ModelCategoryFilter.REASONING to reasoningCount)
            if (visionCount > 0) add(ModelCategoryFilter.VISION to visionCount)
            if (toolsCount > 0) add(ModelCategoryFilter.TOOLS to toolsCount)
        }
    }

    val filtered = remember(liveModels, searchQuery, activeFilter, sortMode) {
        val q = searchQuery.trim()
        val base = liveModels.filter { m ->
            val matchesFilter = when (activeFilter) {
                ModelCategoryFilter.ALL -> true
                ModelCategoryFilter.FREE -> m.priceTier == ModelPriceTier.FREE
                ModelCategoryFilter.PAID -> m.priceTier == ModelPriceTier.PAID
                ModelCategoryFilter.REASONING -> m.supportsReasoning
                ModelCategoryFilter.VISION -> m.supportsVision
                ModelCategoryFilter.TOOLS -> m.supportsTools
            }
            val matchesSearch = q.isBlank() ||
                m.id.contains(q, ignoreCase = true) ||
                m.displayName.contains(q, ignoreCase = true) ||
                m.priceLabel.contains(q, ignoreCase = true)
            matchesFilter && matchesSearch
        }
        when (sortMode) {
            ModelSortMode.SMART -> base
            ModelSortMode.FREE_FIRST -> base.sortedWith(
                compareBy<AiModelOption> {
                    when (it.priceTier) {
                        ModelPriceTier.FREE -> 0
                        ModelPriceTier.UNKNOWN -> 1
                        ModelPriceTier.PAID -> 2
                    }
                }.thenBy { it.displayName.lowercase() }
            )
            ModelSortMode.CONTEXT -> base.sortedWith(
                compareByDescending<AiModelOption> { parseContextTokens(it.contextWindow) }
                    .thenBy { it.displayName.lowercase() }
            )
            ModelSortMode.ALPHA -> base.sortedBy { it.displayName.lowercase() }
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleLarge, color = DiscordTextPrimary)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ProviderBadgeChip(provider)
                        Text(
                            text = if (liveModels.isNotEmpty()) "${liveModels.size} live from API" else "Live API Catalog",
                            style = MaterialTheme.typography.labelMedium,
                            color = DiscordTextSecondary
                        )
                    }
                }
                OutlinedButton(
                    onClick = { triggerLiveFetch() },
                    enabled = !isFetching,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (isFetching) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Refresh")
                }
            }

            RukaField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = "",
                placeholder = "Search retrieved models or type custom ID...",
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = DiscordTextMuted) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Clear, contentDescription = "Clear search", tint = DiscordTextMuted)
                        }
                    }
                },
                modifier = Modifier.testTag("model_selector_search_input")
            )

            if (availableFilters.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availableFilters.forEach { (filterEnum, count) ->
                        val chipColor = when (filterEnum) {
                            ModelCategoryFilter.FREE -> DiscordOnline
                            ModelCategoryFilter.REASONING -> DiscordCyan
                            else -> DiscordBlurple
                        }
                        FilterChip(
                            selected = activeFilter == filterEnum,
                            onClick = { activeFilter = filterEnum },
                            label = { Text("${filterEnum.label} ($count)") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = chipColor,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }

            if (liveModels.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Sort:",
                        style = MaterialTheme.typography.labelSmall,
                        color = DiscordTextMuted
                    )
                    ModelSortMode.entries.forEach { mode ->
                        FilterChip(
                            selected = sortMode == mode,
                            onClick = { sortMode = mode },
                            label = { Text(mode.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = DiscordRail,
                                selectedLabelColor = DiscordCyan
                            )
                        )
                    }
                }
            }

            if (!fetchError.isNullOrBlank()) {
                Surface(
                    color = DiscordDanger.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = fetchError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = DiscordDanger,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 380.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isFetching && liveModels.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(color = DiscordBlurple)
                            Text(
                                text = "Retrieving live models & metadata from ${provider.displayName}...",
                                style = MaterialTheme.typography.bodySmall,
                                color = DiscordTextSecondary
                            )
                        }
                    }
                }

                items(filtered, key = { it.id }) { item ->
                    val isSelected = selectedModelId.equals(item.id, ignoreCase = true)
                    Surface(
                        color = if (isSelected) DiscordBlurple.copy(alpha = 0.22f) else DiscordRail,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isSelected) Modifier.border(1.dp, DiscordBlurple, RoundedCornerShape(14.dp))
                                else Modifier
                            )
                            .clickable {
                                onSelectModel(item.id)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = item.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = DiscordTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    when (item.priceTier) {
                                        ModelPriceTier.FREE -> StatusPill(label = item.priceLabel.ifBlank { "FREE" }, color = DiscordOnline)
                                        ModelPriceTier.PAID -> StatusPill(label = item.priceLabel.ifBlank { "PAID" }, color = DiscordBlurple)
                                        ModelPriceTier.UNKNOWN -> Unit
                                    }
                                    if (item.supportsReasoning) {
                                        StatusPill(label = "Reasoning", color = DiscordCyan)
                                    }
                                    if (item.supportsVision) {
                                        StatusPill(label = "Vision", color = Color(0xFFEB459E))
                                    }
                                    if (item.supportsTools) {
                                        StatusPill(label = "Tools", color = Color(0xFFF0B232))
                                    }
                                    if (item.contextWindow.isNotBlank()) {
                                        StatusPill(label = item.contextWindow, color = DiscordTextSecondary)
                                    }
                                }
                                Text(
                                    text = item.id,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DiscordTextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isSelected) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = DiscordBlurple)
                            }
                        }
                    }
                }

                val trimmed = searchQuery.trim()
                if (trimmed.isNotBlank() && filtered.none { it.id.equals(trimmed, ignoreCase = true) }) {
                    item {
                        Surface(
                            color = DiscordBlurple.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectModel(trimmed)
                                    onDismiss()
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, tint = DiscordCyan)
                                Text(
                                    text = "Use custom model ID: \"$trimmed\"",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = DiscordTextPrimary
                                )
                            }
                        }
                    }
                }

                if (!isFetching && filtered.isEmpty() && searchQuery.isBlank() && fetchError.isNullOrBlank()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No ${activeFilter.label.lowercase()} models retrieved. Try All or Refresh.",
                                style = MaterialTheme.typography.bodySmall,
                                color = DiscordTextMuted
                            )
                        }
                    }
                }
            }

            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                Text("Close")
            }
        }
    }
}
