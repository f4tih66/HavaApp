package com.kampplus.hava

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Gerçek uygulama (Hilt + Room + DataStore) üzerinde uçtan uca navigasyon testi.
 */
@RunWith(AndroidJUnit4::class)
class AppNavigationTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun bottomNavigationAndBackButtonWork() {
        compose.onNodeWithTag("nav_weather").assertIsSelected()
        compose.onNodeWithTag("search_field").assertIsDisplayed()

        compose.onNodeWithTag("nav_favorites").performClick()
        compose.onNodeWithTag("favorites_title").assertIsDisplayed()
        compose.onNodeWithTag("nav_favorites").assertIsSelected()

        Espresso.pressBack()
        compose.onNodeWithTag("nav_weather").assertIsSelected()
        compose.onNodeWithTag("search_field").assertIsDisplayed()
    }
}
