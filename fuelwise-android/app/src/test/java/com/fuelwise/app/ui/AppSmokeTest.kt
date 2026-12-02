package com.fuelwise.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Drives the real activity through every tab on sample data. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h2400dp-xxhdpi")
class AppSmokeTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) = rule.onRoot().captureRoboImage("build/screens/$name.png")

    @Test fun walksEveryScreenOnSampleData() {
        // No Health Connect under Robolectric, so the app offers sample data.
        rule.waitUntil(5000) { rule.onAllNodesWithText("Try sample data").fetchSemanticsNodes().isNotEmpty() }
        shot("0-first-run")
        rule.onNodeWithText("Try sample data").performClick()
        rule.onNodeWithText("Clear sample data").assertIsDisplayed()
        rule.onNodeWithText("Body composition").performScrollTo().assertIsDisplayed()
        shot("1-today")

        rule.onNodeWithText("Meals").performClick()
        rule.onNodeWithText("Breakfast").assertIsDisplayed()
        rule.onNodeWithText("Why these numbers?").performClick()
        rule.onAllNodesWithText("Swap").onFirst().performScrollTo().performClick()
        rule.onAllNodesWithText("Mark eaten").onFirst().performScrollTo().performClick()
        rule.onNodeWithText("✓ Eaten").assertIsDisplayed()
        shot("2-meals")

        rule.onNodeWithText("Goals").performClick()
        rule.onNodeWithText("Lean bulk").performClick()
        rule.onNodeWithText("% surplus)", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Add milestone").performScrollTo().performClick()
        rule.onNodeWithText("Body fat").performScrollTo().performClick()
        rule.onNodeWithText("Target (%)").performTextInput("18")
        rule.onNodeWithText("Save milestone").performScrollTo().performClick()
        rule.onNodeWithText("Body fat: 18.0 %").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Save profile").performScrollTo().performClick()
        shot("3-goals")

        rule.onNodeWithText("Progress").performClick()
        rule.onAllNodesWithText("Possible reasons").onFirst().performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("90 days").performScrollTo().performClick()
        rule.onNodeWithText("Calories burned").performScrollTo().assertIsDisplayed()
        shot("4-progress")
    }
}
