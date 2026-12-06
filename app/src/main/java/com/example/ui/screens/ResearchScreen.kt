package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Biotech
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.CatalogModel
import com.example.ai.GroundingCitation
import com.example.ai.ModelCapability
import com.example.ai.ProviderId
import com.example.ui.components.CitationsChipRow
import com.example.ui.components.EmptyStudioState
import com.example.ui.components.MarkdownMessageContent
import com.example.ui.components.StudioBannerHeader
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioGradientStyle
import com.example.ui.components.StudioIconKind
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily

@Composable
fun ResearchScreen(
    catalog: List<CatalogModel>,
    workspaceId: String,
    selectedModelId: String = "gemini-3.8-flash",
    selectedProviderId: ProviderId = ProviderId.GEMINI,
    connectedProviderIds: Set<ProviderId> = setOf(ProviderId.GEMINI),
    researchReport: String,
    citations: List<GroundingCitation>,
    isResearching: Boolean,
    onSelectModel: (CatalogModel) -> Unit = {},
    onRunResearch: (question: String, model: CatalogModel) -> Unit,
    onSaveFindingToKnowledge: (title: String, body: String, citations: List<GroundingCitation>) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var query by remember { mutableStateOf("") }
    var savedBanner by remember { mutableStateOf(false) }

    val researchCandidates = remember(catalog, connectedProviderIds, selectedModelId, selectedProviderId) {
        val eligible = catalog.filter {
            it.providerId != ProviderId.PUTER || ProviderId.PUTER in connectedProviderIds
        }.ifEmpty { catalog }
        eligible.filter {
            ModelCapability.SEARCH_GROUNDING in it.capabilities ||
                it.providerId == ProviderId.GEMINI ||
                (it.providerId in connectedProviderIds && it.isFree)
        }.ifEmpty { eligible }
            .sortedWith(
                compareByDescending<CatalogModel> { it.id == selectedModelId && it.providerId == selectedProviderId }
                    .thenByDescending { ModelCapability.SEARCH_GROUNDING in it.capabilities }
                    .thenByDescending { it.providerId == ProviderId.GEMINI }
                    .thenByDescending { it.providerId == ProviderId.POLLINATIONS }
                    .thenByDescending { it.providerId in connectedProviderIds }
                    .thenByDescending { it.isFree }
            )
    }
    var researchModel by remember(selectedModelId, selectedProviderId, researchCandidates) {
        mutableStateOf(
            researchCandidates.firstOrNull { it.id == selectedModelId && it.providerId == selectedProviderId }
                ?: researchCandidates.firstOrNull { it.id == "gemini-3.8-flash" }
                ?: researchCandidates.firstOrNull { it.id == "gemini-4-argon" }
                ?: researchCandidates.firstOrNull()
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            StudioBannerHeader(
                title = "Web Research Workbench",
                subtitle = "Answers backed by live web sources, separating facts from open questions.",
                badge = "GROUNDED VIA ${researchModel?.displayName?.uppercase() ?: "GEMINI"}",
                studioIconKind = StudioIconKind.RESEARCH,
                style = StudioGradientStyle.AURORA
            )
        }

        if (researchCandidates.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    researchCandidates.take(5).forEach { m ->
                        FilterChip(
                            selected = researchModel?.id == m.id && researchModel?.providerId == m.providerId,
                            onClick = {
                                researchModel = m
                                onSelectModel(m)
                            },
                            label = {
                                Text(
                                    text = m.displayName,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 11.sp
                                )
                            }
                        )
                    }
                }
            }
        }

        item {
            StudioCard {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it; savedBanner = false },
                        label = { Text("Research Question or Technical Verification Query") },
                        placeholder = { Text("e.g. Compare HTML5 Canvas 2D vs WebGL frame pacing for interactive mini-games") },
                        minLines = 3,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("research_query_input")
                    )
                    Button(
                        onClick = { researchModel?.let { onRunResearch(query, it) } },
                        enabled = query.isNotBlank() && !isResearching && researchModel != null,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.testTag("research_run_button")
                    ) {
                        if (isResearching) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.Public, null, Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isResearching) "Investigating..." else "Investigate with Search",
                            fontFamily = SpaceGroteskFamily
                        )
                    }
                }
            }
        }

        if (researchReport.isBlank() && !isResearching) {
            item {
                EmptyStudioState(
                    icon = Icons.Outlined.Biotech,
                    title = "Grounded Research Pipeline Ready",
                    subtitle = "Results automatically surface web citations and can be archived directly into your Knowledge Graph."
                )
            }
        }

        if (researchReport.isNotBlank()) {
            item {
                StudioCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        MarkdownMessageContent(markdown = researchReport)
                        CitationsChipRow(citations = citations)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    onSaveFindingToKnowledge(
                                        query.take(64).ifBlank { "Research Note" },
                                        researchReport,
                                        citations
                                    )
                                    savedBanner = true
                                },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.testTag("research_save_knowledge_btn")
                            ) {
                                Icon(Icons.Outlined.BookmarkAdd, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (savedBanner) "Saved ✓" else "Save to Knowledge")
                            }
                            OutlinedButton(
                                onClick = { clipboard.setText(AnnotatedString(researchReport)) },
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Copy Report")
                            }
                        }
                    }
                }
            }
        }
    }
}
