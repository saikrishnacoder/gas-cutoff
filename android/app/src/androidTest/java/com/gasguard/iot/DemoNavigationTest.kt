package com.gasguard.iot

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DemoNavigationTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()

    @Test fun demoCanOpenWithoutCredentials() {
        fun visible(text: String) = app.onAllNodesWithText(text, ignoreCase = true)
            .fetchSemanticsNodes().isNotEmpty()
        app.waitUntil(10000) {
            visible("Skip introduction") || visible("Enter demo") || visible("Pipeline overview")
        }
        if (visible("Skip introduction"))
            app.onNodeWithText("Skip introduction", ignoreCase = true).performClick()
        if (visible("Enter demo"))
            app.onNodeWithText("Enter demo", ignoreCase = true).performClick()
        app.onNodeWithText("Pipeline overview", ignoreCase = true).assertIsDisplayed()
        app.onNodeWithText("History", ignoreCase = true).performClick()
        app.onNodeWithText("Home", ignoreCase = true).performClick()
        app.onNodeWithText("Pipeline overview", ignoreCase = true).assertIsDisplayed()
    }
}
