package com.kampplus.hava.presentation

import com.kampplus.hava.core.result.AeroError
import com.kampplus.hava.core.result.AeroResult
import com.kampplus.hava.domain.advisor.OutfitAdvisorEngine
import com.kampplus.hava.domain.scorer.CarWashActivityScorer
import com.kampplus.hava.domain.scorer.LaundryActivityScorer
import com.kampplus.hava.domain.usecase.EvaluateActivityScoresUseCase
import com.kampplus.hava.domain.usecase.GetCityDashboardUseCase
import com.kampplus.hava.domain.usecase.SearchLocationsUseCase
import com.kampplus.hava.domain.usecase.ToggleFavoriteCityUseCase
import com.kampplus.hava.presentation.mapper.WeatherDomainToUiMapper
import com.kampplus.hava.presentation.weather.WeatherContent
import com.kampplus.hava.presentation.weather.WeatherEvent
import com.kampplus.hava.presentation.weather.WeatherMessage
import com.kampplus.hava.presentation.weather.WeatherViewModel
import com.kampplus.hava.testutil.ANKARA
import com.kampplus.hava.testutil.FakeClock
import com.kampplus.hava.testutil.FakeFavoritesRepository
import com.kampplus.hava.testutil.FakeGeocodingRepository
import com.kampplus.hava.testutil.FakeLocationProvider
import com.kampplus.hava.testutil.FakePreferencesStore
import com.kampplus.hava.testutil.FakeWeatherRepository
import com.kampplus.hava.testutil.ISTANBUL
import com.kampplus.hava.testutil.KADIKOY
import com.kampplus.hava.testutil.MainDispatcherRule
import com.kampplus.hava.testutil.USKUDAR
import com.kampplus.hava.testutil.testSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WeatherViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private val clock = FakeClock()
    private val weather = FakeWeatherRepository()
    private val geocoding = FakeGeocodingRepository()
    private val favorites = FakeFavoritesRepository(clock)
    private val location = FakeLocationProvider()
    private lateinit var prefs: FakePreferencesStore

    private fun createViewModel(initialCity: com.kampplus.hava.domain.model.CityLocation? = ISTANBUL): WeatherViewModel {
        prefs = FakePreferencesStore(initialCity)
        return WeatherViewModel(
            getCityDashboard = GetCityDashboardUseCase(
                weather, favorites, OutfitAdvisorEngine(),
                EvaluateActivityScoresUseCase(setOf(CarWashActivityScorer(), LaundryActivityScorer()))
            ),
            searchLocations = SearchLocationsUseCase(geocoding),
            toggleFavoriteCity = ToggleFavoriteCityUseCase(favorites),
            favoritesRepository = favorites,
            preferences = prefs,
            locationProvider = location,
            uiMapper = WeatherDomainToUiMapper(clock),
            clock = clock
        )
    }

    private fun TestScope.collectMessages(vm: WeatherViewModel): MutableList<WeatherMessage> {
        val messages = mutableListOf<WeatherMessage>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.messages.collect { messages += it } }
        return messages
    }

    private val WeatherViewModel.loadedCityName: String?
        get() = (state.value.content as? WeatherContent.Loaded)?.model?.city?.name

    @Test
    fun `first launch without saved city shows welcome instead of a hardcoded city`() = runTest(mainRule.dispatcher) {
        val vm = createViewModel(initialCity = null)
        advanceUntilIdle()
        assertEquals(WeatherContent.Welcome, vm.state.value.content)
        assertTrue(weather.requests.isEmpty())
    }

    @Test
    fun `saved city is restored and loaded on start`() = runTest(mainRule.dispatcher) {
        val vm = createViewModel(initialCity = ISTANBUL)
        advanceUntilIdle()
        assertEquals("İstanbul", vm.loadedCityName)
    }

    @Test
    fun `timeout shows retryable error instead of infinite loading`() = runTest(mainRule.dispatcher) {
        weather.failAll = AeroError.Timeout
        val vm = createViewModel()
        advanceUntilIdle()
        val content = vm.state.value.content
        assertTrue(content is WeatherContent.Error)
        assertTrue((content as WeatherContent.Error).isRetryable)

        weather.failAll = null
        vm.onEvent(WeatherEvent.Retry)
        advanceUntilIdle()
        assertEquals("İstanbul", vm.loadedCityName)
    }

    @Test
    fun `search results are shown and selecting one loads it, persists it and adds to recents`() = runTest(mainRule.dispatcher) {
        geocoding.result = AeroResult.Success(listOf(ANKARA))
        val vm = createViewModel()
        advanceUntilIdle()

        vm.onEvent(WeatherEvent.QueryChanged("Ank"))
        advanceUntilIdle()
        assertEquals(listOf(ANKARA), vm.state.value.search.results)

        vm.onEvent(WeatherEvent.CitySelected(ANKARA))
        advanceUntilIdle()
        assertEquals("Ankara", vm.loadedCityName)
        assertEquals(ANKARA, prefs.selected.value)
        assertEquals(listOf(ANKARA), prefs.recent.value)
        assertEquals("", vm.state.value.search.query)
    }

    @Test
    fun `search failure or empty result never replaces the loaded dashboard`() = runTest(mainRule.dispatcher) {
        val vm = createViewModel()
        advanceUntilIdle()

        geocoding.result = AeroResult.Failure(AeroError.NetworkOffline)
        vm.onEvent(WeatherEvent.QueryChanged("Rize"))
        advanceUntilIdle()
        assertEquals(AeroError.NetworkOffline.userMessage, vm.state.value.search.errorMessage)
        assertEquals("İstanbul", vm.loadedCityName)

        geocoding.result = AeroResult.Success(emptyList())
        vm.onEvent(WeatherEvent.QueryChanged("Xyzabc"))
        advanceUntilIdle()
        assertTrue(vm.state.value.search.showNoResults)
        assertEquals("İstanbul", vm.loadedCityName)

        vm.onEvent(WeatherEvent.ClearSearch)
        advanceUntilIdle()
        assertFalse(vm.state.value.search.isActive)
        assertEquals("İstanbul", vm.loadedCityName)
    }

    @Test
    fun `search is debounced so fast typing sends a single request`() = runTest(mainRule.dispatcher) {
        val vm = createViewModel()
        advanceUntilIdle()
        vm.onEvent(WeatherEvent.QueryChanged("An"))
        vm.onEvent(WeatherEvent.QueryChanged("Ank"))
        vm.onEvent(WeatherEvent.QueryChanged("Anka"))
        advanceUntilIdle()
        assertEquals(listOf("Anka"), geocoding.queries)
    }

    @Test
    fun `toggling favorite adds and removes it and state follows the database`() = runTest(mainRule.dispatcher) {
        val vm = createViewModel()
        val messages = collectMessages(vm)
        advanceUntilIdle()
        assertFalse(vm.state.value.isFavorite)

        vm.onEvent(WeatherEvent.ToggleFavorite)
        advanceUntilIdle()
        assertTrue(vm.state.value.isFavorite)
        assertEquals(1, favorites.favorites.value.size)
        assertEquals(WeatherMessage.FavoriteAdded("İstanbul"), messages.last())

        vm.onEvent(WeatherEvent.ToggleFavorite)
        advanceUntilIdle()
        assertFalse(vm.state.value.isFavorite)
        assertTrue(favorites.favorites.value.isEmpty())
    }

    @Test
    fun `rapid double tap on favorite results in exactly one change`() = runTest(mainRule.dispatcher) {
        val vm = createViewModel()
        advanceUntilIdle()
        vm.onEvent(WeatherEvent.ToggleFavorite)
        vm.onEvent(WeatherEvent.ToggleFavorite)
        advanceUntilIdle()
        assertEquals(1, favorites.favorites.value.size)
        assertTrue(vm.state.value.isFavorite)
    }

    @Test
    fun `favorite removed elsewhere is reflected immediately`() = runTest(mainRule.dispatcher) {
        favorites.seed(ISTANBUL to 20.0)
        val vm = createViewModel()
        advanceUntilIdle()
        assertTrue(vm.state.value.isFavorite)

        favorites.removeFavorite(ISTANBUL.id) // ör. Favoriler ekranından silindi
        advanceUntilIdle()
        assertFalse(vm.state.value.isFavorite)
    }

    @Test
    fun `nearby district does not count as favorite (no coordinate collisions)`() = runTest(mainRule.dispatcher) {
        favorites.seed(USKUDAR to 15.0)
        val vm = createViewModel(initialCity = KADIKOY)
        advanceUntilIdle()
        assertFalse(vm.state.value.isFavorite)

        vm.onEvent(WeatherEvent.ToggleFavorite)
        advanceUntilIdle()
        assertEquals(setOf(USKUDAR.id, KADIKOY.id), favorites.favorites.value.map { it.city.id }.toSet())
    }

    @Test
    fun `undo after removal restores only the same city`() = runTest(mainRule.dispatcher) {
        favorites.seed(ISTANBUL to 20.0)
        val vm = createViewModel()
        advanceUntilIdle()
        vm.onEvent(WeatherEvent.ToggleFavorite)
        advanceUntilIdle()
        assertFalse(vm.state.value.isFavorite)

        vm.onEvent(WeatherEvent.UndoFavoriteRemoval(ANKARA.id)) // farklı şehir: yok sayılır
        advanceUntilIdle()
        assertFalse(vm.state.value.isFavorite)

        vm.onEvent(WeatherEvent.UndoFavoriteRemoval(ISTANBUL.id))
        advanceUntilIdle()
        assertTrue(vm.state.value.isFavorite)
    }

    @Test
    fun `storage failure keeps state and reports an error`() = runTest(mainRule.dispatcher) {
        favorites.failWrites = true
        val vm = createViewModel()
        val messages = collectMessages(vm)
        advanceUntilIdle()
        vm.onEvent(WeatherEvent.ToggleFavorite)
        advanceUntilIdle()
        assertFalse(vm.state.value.isFavorite)
        assertFalse(vm.state.value.isFavoriteBusy)
        assertTrue(messages.last() is WeatherMessage.Error)
    }

    @Test
    fun `unit preference is persisted and applied to temperatures`() = runTest(mainRule.dispatcher) {
        weather.defaultTemp = 20.0
        val vm = createViewModel()
        advanceUntilIdle()
        assertEquals("20°", (vm.state.value.content as WeatherContent.Loaded).model.temperature)

        vm.onEvent(WeatherEvent.SetUnit(true))
        advanceUntilIdle()
        assertTrue(prefs.fahrenheit.value)
        assertEquals("68°", (vm.state.value.content as WeatherContent.Loaded).model.temperature)
    }

    @Test
    fun `failed pull to refresh keeps existing data and shows a message`() = runTest(mainRule.dispatcher) {
        val vm = createViewModel()
        val messages = collectMessages(vm)
        advanceUntilIdle()

        weather.failAll = AeroError.NetworkOffline
        vm.onEvent(WeatherEvent.Refresh)
        advanceUntilIdle()
        assertEquals("İstanbul", vm.loadedCityName)
        assertFalse(vm.state.value.isRefreshing)
        assertEquals(WeatherMessage.Error(AeroError.NetworkOffline.userMessage), messages.last())
        assertTrue(weather.requests.last().second) // forceRefresh = true
    }

    @Test
    fun `loading a favorite city refreshes its stored weather`() = runTest(mainRule.dispatcher) {
        favorites.seed(ISTANBUL to 5.0)
        weather.results[ISTANBUL.id] = AeroResult.Success(testSnapshot(ISTANBUL, tempC = 18.0, fetchedAt = clock.now))
        createViewModel()
        advanceUntilIdle()
        assertEquals(18.0, favorites.favorites.value.single().lastTempC, 0.0)
    }

    @Test
    fun `use my location selects the located city`() = runTest(mainRule.dispatcher) {
        val vm = createViewModel(initialCity = null)
        advanceUntilIdle()
        vm.onEvent(WeatherEvent.UseMyLocation)
        advanceUntilIdle()
        assertEquals("Ankara", vm.loadedCityName)
        assertFalse(vm.state.value.isLocating)
        assertTrue(prefs.recent.value.isEmpty()) // konum seçimi "son aramalar"a eklenmez
    }

    @Test
    fun `location failure shows message and keeps welcome screen`() = runTest(mainRule.dispatcher) {
        location.result = AeroResult.Failure(AeroError.LocationUnavailable)
        val vm = createViewModel(initialCity = null)
        val messages = collectMessages(vm)
        advanceUntilIdle()
        vm.onEvent(WeatherEvent.UseMyLocation)
        advanceUntilIdle()
        assertEquals(WeatherContent.Welcome, vm.state.value.content)
        assertEquals(WeatherMessage.Error(AeroError.LocationUnavailable.userMessage), messages.last())
    }

    @Test
    fun `stale data is refreshed when screen resumes`() = runTest(mainRule.dispatcher) {
        weather.results[ISTANBUL.id] = AeroResult.Success(testSnapshot(ISTANBUL, fetchedAt = clock.now))
        val vm = createViewModel()
        advanceUntilIdle()
        val before = weather.requests.size

        vm.onEvent(WeatherEvent.ScreenResumed)
        advanceUntilIdle()
        assertEquals(before, weather.requests.size) // taze veri: istek yok

        clock.now += 6 * 60 * 1000L
        vm.onEvent(WeatherEvent.ScreenResumed)
        advanceUntilIdle()
        assertEquals(before + 1, weather.requests.size)
        assertNull(vm.state.value.search.errorMessage)
    }
}
