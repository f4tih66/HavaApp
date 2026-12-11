package com.kampplus.hava.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kampplus.hava.domain.advisor.OutfitAdvisorEngine
import com.kampplus.hava.domain.usecase.CityDashboardDomainBundle
import com.kampplus.hava.presentation.mapper.WeatherDomainToUiMapper
import com.kampplus.hava.presentation.theme.HavaAppTheme
import com.kampplus.hava.presentation.weather.SearchUiState
import com.kampplus.hava.presentation.weather.WeatherContent
import com.kampplus.hava.presentation.weather.WeatherEvent
import com.kampplus.hava.presentation.weather.WeatherScreen
import com.kampplus.hava.presentation.weather.WeatherUiState
import com.kampplus.hava.testutil.ANKARA
import com.kampplus.hava.testutil.ISTANBUL
import com.kampplus.hava.testutil.testSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h740dp")
class WeatherScreenUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<WeatherEvent>()

    private fun loadedState(isFavorite: Boolean = false, isFavoriteBusy: Boolean = false): WeatherUiState {
        val snapshot = testSnapshot(ISTANBUL, tempC = 21.0)
        val model = WeatherDomainToUiMapper { snapshot.fetchedAtEpochMs }.mapBundleToUiModel(
            CityDashboardDomainBundle(snapshot, OutfitAdvisorEngine().advise(snapshot), emptyList()),
            useFahrenheit = false
        )
        return WeatherUiState(
            content = WeatherContent.Loaded(model),
            isFavorite = isFavorite,
            isFavoriteBusy = isFavoriteBusy
        )
    }

    private fun setContent(state: WeatherUiState) {
        compose.setContent {
            HavaAppTheme {
                WeatherScreen(state = state, onEvent = { events += it }, onRequestLocation = {}, onShare = {})
            }
        }
    }

    @Test
    fun loadedDashboardShowsCityTemperatureAndAttribution() {
        setContent(loadedState())
        compose.onNodeWithText("İstanbul").assertIsDisplayed()
        compose.onNodeWithTag("hero_temperature").assertIsDisplayed()
        compose.onNodeWithText("21°").assertIsDisplayed()
    }

    @Test
    fun favoriteButtonReflectsStateAndSendsToggle() {
        setContent(loadedState(isFavorite = false))
        compose.onNodeWithContentDescription("Favorilere ekle").performClick()
        assertEquals(listOf<WeatherEvent>(WeatherEvent.ToggleFavorite), events)
    }

    @Test
    fun favoriteButtonShowsRemoveActionWhenFavorite() {
        setContent(loadedState(isFavorite = true))
        compose.onNodeWithContentDescription("Favorilerden çıkar").assertIsDisplayed()
    }

    @Test
    fun favoriteButtonIsDisabledWhileSaving() {
        setContent(loadedState(isFavoriteBusy = true))
        compose.onNodeWithTag("favorite_button").assertIsNotEnabled()
    }

    @Test
    fun unitToggleSendsSelectedUnit() {
        setContent(loadedState())
        compose.onNodeWithTag("unit_f").performClick()
        assertEquals(WeatherEvent.SetUnit(true), events.last())
    }

    @Test
    fun typingInSearchSendsQueryEvents() {
        setContent(loadedState())
        compose.onNodeWithTag("search_field").performTextInput("Ank")
        assertTrue(events.any { it is WeatherEvent.QueryChanged && it.query == "Ank" })
    }

    @Test
    fun searchResultsAreShownAndSelectable() {
        setContent(loadedState().copy(search = SearchUiState(query = "Ank", results = listOf(ANKARA))))
        compose.onNodeWithTag("search_panel").assertIsDisplayed()
        compose.onNodeWithText("Ankara").performClick()
        assertEquals(WeatherEvent.CitySelected(ANKARA), events.last())
    }

    @Test
    fun noResultsMessageIsShown() {
        setContent(loadedState().copy(search = SearchUiState(query = "Xyz", showNoResults = true)))
        compose.onNodeWithText("“Xyz” için sonuç bulunamadı").assertIsDisplayed()
    }

    @Test
    fun welcomeScreenOffersLocationAndPopularCities() {
        setContent(WeatherUiState(content = WeatherContent.Welcome))
        compose.onNodeWithText("Hava Asistanım’a hoş geldin").assertIsDisplayed()
        compose.onNodeWithText("Ankara").performClick()
        assertTrue(events.last() is WeatherEvent.CitySelected)
    }

    @Test
    fun errorStateOffersRetry() {
        setContent(WeatherUiState(content = WeatherContent.Error("Zaman Aşımı", "Tekrar deneyin", isRetryable = true)))
        compose.onNodeWithText("Tekrar dene").performClick()
        assertEquals(WeatherEvent.Retry, events.last())
    }

    @Test
    fun offlineBannerIsShownForCachedData() {
        val state = loadedState()
        val content = state.content as WeatherContent.Loaded
        setContent(state.copy(content = WeatherContent.Loaded(content.model.copy(isOffline = true))))
        compose.onNodeWithTag("offline_banner").assertIsDisplayed()
    }
}
