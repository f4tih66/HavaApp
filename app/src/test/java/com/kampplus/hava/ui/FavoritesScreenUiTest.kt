package com.kampplus.hava.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kampplus.hava.domain.model.FavoriteCity
import com.kampplus.hava.presentation.favorites.FavoritesEvent
import com.kampplus.hava.presentation.favorites.FavoritesScreen
import com.kampplus.hava.presentation.favorites.FavoritesUiState
import com.kampplus.hava.presentation.mapper.WeatherDomainToUiMapper
import com.kampplus.hava.presentation.theme.HavaAppTheme
import com.kampplus.hava.testutil.ANKARA
import com.kampplus.hava.testutil.ISTANBUL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h740dp")
class FavoritesScreenUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<FavoritesEvent>()
    private var openedWeather = false
    private val mapper = WeatherDomainToUiMapper { 1_765_000_000_000L }

    private fun setContent(state: FavoritesUiState) {
        compose.setContent {
            HavaAppTheme {
                FavoritesScreen(state = state, onEvent = { events += it }, onOpenWeather = { openedWeather = true })
            }
        }
    }

    private fun favorite(city: com.kampplus.hava.domain.model.CityLocation, temp: Double) =
        FavoriteCity(city, temp, temp, 1, 10, 0L, 1_765_000_000_000L)

    @Test
    fun emptyStateGuidesUserToWeatherScreen() {
        setContent(FavoritesUiState(isLoading = false))
        compose.onNodeWithText("Henüz favori şehrin yok").assertIsDisplayed()
        compose.onNodeWithText("Şehir ara").performClick()
        assertTrue(openedWeather)
    }

    @Test
    fun favoritesAreListedWithComparisonAndCanBeOpened() {
        val items = listOf(
            mapper.mapFavoriteToUi(favorite(ISTANBUL, 20.0), ISTANBUL, 20.0, false),
            mapper.mapFavoriteToUi(favorite(ANKARA, 12.0), ISTANBUL, 20.0, false)
        )
        setContent(FavoritesUiState(isLoading = false, items = items))
        compose.onNodeWithText("📍 Şu an görüntülenen şehir").assertIsDisplayed()
        compose.onNodeWithText("İstanbul şehrine göre 8° daha serin").assertIsDisplayed()

        compose.onNodeWithText("Ankara").performClick()
        assertEquals(FavoritesEvent.Select(ANKARA), events.last())
        assertTrue(openedWeather)
    }

    @Test
    fun deleteButtonRemovesFavorite() {
        val items = listOf(mapper.mapFavoriteToUi(favorite(ANKARA, 12.0), ISTANBUL, 20.0, false))
        setContent(FavoritesUiState(isLoading = false, items = items))
        compose.onNodeWithContentDescription("Ankara favorilerden kaldır").performClick()
        assertEquals(FavoritesEvent.Remove(ANKARA.id), events.last())
    }
}
