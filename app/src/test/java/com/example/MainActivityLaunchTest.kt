package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.firebase.FirebaseApp
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainActivityLaunchTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun appLaunchesSplashThenOnboardingThenAuth() {
        composeRule.waitForIdle()
        // Splash screen should show VaultX title immediately without crashing
        composeRule.onNodeWithText("VaultX").assertIsDisplayed()

        // Wait for AppLockViewModel's real coroutine splash delay (1300ms)
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            runCatching {
                composeRule.onNodeWithTag("onboarding_skip_btn").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }

        // Onboarding should appear with Skip button
        composeRule.onNodeWithTag("onboarding_skip_btn").performClick()

        // Wait for DataStore write and AuthScreen to appear
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            runCatching {
                composeRule.onNodeWithText("Sign in to VaultX").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag("google_sign_in_btn").assertExists()
        assertNotNull(FirebaseApp.getInstance())
    }
}
