package com.kampplus.hava.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kampplus.hava.presentation.navigation.TopLevelDestination
import com.kampplus.hava.presentation.navigation.navigateToTopLevel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Uygulamanın gerçek navigasyon kuralı (navigateToTopLevel) ile alt menü ve geri tuşu davranışı.
 * Ekran içerikleri Hilt gerektirmemesi için basit metinlerle değiştirilmiştir.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class NavigationUiTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var navController: NavHostController

    private fun setContent() {
        compose.setContent {
            navController = rememberNavController()
            val entry by navController.currentBackStackEntryAsState()
            androidx.compose.foundation.layout.Column {
                NavHost(navController, startDestination = TopLevelDestination.WEATHER.route, modifier = Modifier.weight(1f)) {
                    composable(TopLevelDestination.WEATHER.route) { Text("weather_screen") }
                    composable(TopLevelDestination.FAVORITES.route) { Text("favorites_screen") }
                }
                NavigationBar {
                    TopLevelDestination.entries.forEach { destination ->
                        NavigationBarItem(
                            selected = entry?.destination?.route == destination.route,
                            onClick = { navController.navigateToTopLevel(destination) },
                            icon = {},
                            label = { Text(destination.route) },
                            modifier = Modifier.testTag("nav_${destination.route}")
                        )
                    }
                }
            }
        }
    }

    private fun pressBack() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun backFromFavoritesReturnsToWeather() {
        setContent()
        compose.onNodeWithTag("nav_favorites").performClick()
        compose.onNodeWithText("favorites_screen").assertIsDisplayed()

        pressBack()
        compose.onNodeWithText("weather_screen").assertIsDisplayed()
    }

    @Test
    fun repeatedTabTapsDoNotGrowBackStack() {
        setContent()
        repeat(3) {
            compose.onNodeWithTag("nav_favorites").performClick()
            compose.onNodeWithTag("nav_weather").performClick()
        }
        compose.onNodeWithTag("nav_favorites").performClick()
        compose.runOnUiThread {
            val routes = navController.currentBackStack.value.mapNotNull { it.destination.route }
            assertEquals(listOf(TopLevelDestination.WEATHER.route, TopLevelDestination.FAVORITES.route), routes)
        }
    }
}
