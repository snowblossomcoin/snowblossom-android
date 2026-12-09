package org.snowblossom.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun appLaunchesAndNavigatesAllTabsCleanly() {
        // Wallets tab is default
        composeRule.onNodeWithText("Wallets").assertIsDisplayed()

        // Open Create Wallet dialog, tap Random Name, verify wallet name field is shown, then Cancel
        composeRule.onNodeWithContentDescription("Create or Import Wallet").performClick()
        composeRule.onNodeWithText("Wallet name").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Random name").performClick()
        composeRule.onNodeWithText("Cancel").performClick()

        // Navigate across all remaining tabs
        composeRule.onNodeWithText("Receive").performClick()

        composeRule.onNodeWithText("Send").performClick()
        composeRule.onNodeWithText("Prepare & Review Transaction").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText("Activity").performClick()
        composeRule.onNodeWithText("History").assertIsDisplayed()

        composeRule.onNodeWithText("Node").performClick()
        composeRule.onNodeWithText("Node Sources").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Security & Key Storage").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Run Crypto & PQC Self-Test").performScrollTo().assertIsDisplayed()
    }
}
