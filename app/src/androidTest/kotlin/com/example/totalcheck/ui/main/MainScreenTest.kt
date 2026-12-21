package com.example.totalcheck.ui.main

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.totalcheck.MainActivity
import org.junit.Rule
import org.junit.Test

/**
 * Real Compose instrumentation smoke tests launching [MainActivity] and asserting that the
 * primary TotalCheck component tree (aligned with `docs/COMPONENTS.md` official `testTag`s)
 * renders cleanly after cold-start Room/DataStore initialization and the 700ms skeleton hold.
 */
class MainScreenTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    private fun waitForMainShellReady() {
        composeTestRule.waitUntil(timeoutMillis = 10_000L) {
            composeTestRule
                .onAllNodesWithTag("capsule_progress_module", useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    @Test
    fun mainActivity_coldStartRendersCoreWorkspaceWithoutCrash() {
        waitForMainShellReady()

        composeTestRule.onNodeWithTag("header_brand_title").assertIsDisplayed()
        composeTestRule.onNodeWithTag("global_settings_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("theme_toggle_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("add_checklist_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("capsule_progress_module").assertIsDisplayed()
        composeTestRule.onNodeWithTag("quick_input_text_field").assertIsDisplayed()
    }

    @Test
    fun mainActivity_opensAndClosesGlobalSettingsModalOverlay() {
        waitForMainShellReady()

        composeTestRule.onNodeWithTag("global_settings_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            composeTestRule
                .onAllNodesWithTag("global_settings_modal_sheet", useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.onNodeWithTag("global_settings_modal_sheet").assertIsDisplayed()

        composeTestRule.onNodeWithTag("close_global_settings_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            composeTestRule
                .onAllNodesWithTag("global_settings_modal_sheet", useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isEmpty()
        }
    }

    @Test
    fun mainActivity_globalSettingsIncludesReliabilityAndQuickAddCards() {
        waitForMainShellReady()

        composeTestRule.onNodeWithTag("global_settings_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            composeTestRule
                .onAllNodesWithTag("global_settings_modal_sheet", useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("global_settings_reliability_card")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("global_settings_quick_add_card")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("global_settings_quick_add_master_switch")
            .performScrollTo()
            .assertIsDisplayed()

        composeTestRule.onNodeWithTag("close_global_settings_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            composeTestRule
                .onAllNodesWithTag("global_settings_modal_sheet", useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isEmpty()
        }
    }
}
