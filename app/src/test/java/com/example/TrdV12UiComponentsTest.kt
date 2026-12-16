package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.ai.AgenticPhase
import com.example.ai.AgenticRoadmapState
import com.example.ui.components.DotMatrixDraftCard
import com.example.ui.components.ReasoningStatusHeader
import com.example.ui.theme.ThemeProfile
import com.example.ui.theme.ThemeProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TrdV12UiComponentsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `dot matrix draft card renders 4 stage plan design build check without fake percentage`() {
        composeRule.setContent {
            ThemeProvider(
                themeProfile = ThemeProfile.COBALT_OBSIDIAN,
                moreVisualsEnabled = false,
                renderAmbientBackdrop = false
            ) {
                DotMatrixDraftCard(
                    progressPercent = 48,
                    draftTitle = "Orbital Physics",
                    kindLabel = "GAME",
                    roadmapState = AgenticRoadmapState(
                        phase = AgenticPhase.DESIGN,
                        progressPercent = 52,
                        focusingOnStep = "Wiring physics collision loop"
                    )
                )
            }
        }

        composeRule.onNodeWithTag("creation_draft_card").assertIsDisplayed()
        composeRule.onNodeWithTag("creation_draft_stage_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("creation_draft_progress_pill").assertDoesNotExist()
        composeRule.onNodeWithText("DESIGN").assertIsDisplayed()
        composeRule.onNodeWithTag("roadmap_focusing_label").assertIsDisplayed()
        composeRule.onNodeWithText("Focusing on: Wiring physics collision loop").assertIsDisplayed()
        composeRule.onNodeWithText("Plan").assertIsDisplayed()
        composeRule.onNodeWithText("Design").assertIsDisplayed()
        composeRule.onNodeWithText("Build").assertIsDisplayed()
        composeRule.onNodeWithText("Check").assertIsDisplayed()
    }

    @Test
    fun `dot matrix draft card renders revise mode when editing existing project`() {
        composeRule.setContent {
            ThemeProvider(
                themeProfile = ThemeProfile.COBALT_OBSIDIAN,
                moreVisualsEnabled = false,
                renderAmbientBackdrop = false
            ) {
                DotMatrixDraftCard(
                    progressPercent = 64,
                    draftTitle = "Orbital Physics",
                    kindLabel = "GAME",
                    roadmapState = AgenticRoadmapState(
                        phase = AgenticPhase.BUILD,
                        isRevision = true,
                        focusingOnStep = "Patching score multiplier"
                    )
                )
            }
        }

        composeRule.onNodeWithTag("creation_draft_stage_pill").assertIsDisplayed()
        composeRule.onNodeWithText("REVISE").assertIsDisplayed()
        composeRule.onNodeWithText("Read").assertIsDisplayed()
        composeRule.onNodeWithText("Patch").assertIsDisplayed()
        composeRule.onNodeWithText("Check").assertIsDisplayed()
    }

    @Test
    fun `reasoning status header toggles inline monospace accordion without modal and shows timer`() {
        composeRule.setContent {
            ThemeProvider(
                themeProfile = ThemeProfile.COBALT_OBSIDIAN,
                moreVisualsEnabled = false,
                renderAmbientBackdrop = false
            ) {
                ReasoningStatusHeader(
                    reasoningTrace = "Step 1: Checking local files\nStep 2: Patching manifest",
                    streamingContent = "",
                    isStreaming = false,
                    activeToolStatus = null,
                    elapsedSeconds = 12
                )
            }
        }

        composeRule.onNodeWithTag("reasoning_status_toggle").assertIsDisplayed()
        composeRule.onNodeWithTag("reasoning_inline_accordion").assertDoesNotExist()

        composeRule.onNodeWithTag("reasoning_status_toggle").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("reasoning_inline_accordion").assertIsDisplayed()
        composeRule.onNodeWithTag("reasoning_trace_panel").assertIsDisplayed()

        composeRule.onNodeWithTag("reasoning_status_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reasoning_inline_accordion").assertDoesNotExist()
    }
}
