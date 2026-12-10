package com.kampplus.hava.presentation

import com.kampplus.hava.core.result.AeroError
import com.kampplus.hava.core.result.AeroResult
import com.kampplus.hava.domain.usecase.RefreshFavoritesWeatherUseCase
import com.kampplus.hava.presentation.favorites.FavoritesEvent
import com.kampplus.hava.presentation.favorites.FavoritesMessage
import com.kampplus.hava.presentation.favorites.FavoritesViewModel
import com.kampplus.hava.presentation.mapper.WeatherDomainToUiMapper
import com.kampplus.hava.presentation.model.TemperatureComparison
import com.kampplus.hava.testutil.ANKARA
import com.kampplus.hava.testutil.FakeClock
import com.kampplus.hava.testutil.FakeFavoritesRepository
import com.kampplus.hava.testutil.FakePreferencesStore
import com.kampplus.hava.testutil.FakeWeatherRepository
import com.kampplus.hava.testutil.ISTANBUL
import com.kampplus.hava.testutil.MainDispatcherRule
import com.kampplus.hava.testutil.testSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FavoritesViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private val clock = FakeClock()
    private val favorites = FakeFavoritesRepository(clock)
    private val weather = FakeWeatherRepository()
    private val prefs = FakePreferencesStore(ISTANBUL)

    private fun createViewModel() = FavoritesViewModel(
        favoritesRepository = favorites,
        weatherRepository = weather,
        refreshFavoritesWeather = RefreshFavoritesWeatherUseCase(favorites, weather),
        preferences = prefs,
        uiMapper = WeatherDomainToUiMapper(clock),
        clock = clock
    )

    @Test
    fun `list reflects stored favorites and compares with the selected city`() = runTest(mainRule.dispatcher) {
        favorites.seed(ISTANBUL to 20.0, ANKARA to 12.0, updatedAt = clock.now)
        val vm = createViewModel()
        backgroundScope.launch { vm.state.collect {} }
        advanceUntilIdle()

        val items = vm.state.value.items
        assertEquals(listOf("İstanbul", "Ankara"), items.map { it.title })
        assertEquals(TemperatureComparison.CURRENT_CITY, items[0].comparison)
        assertEquals(TemperatureComparison.COLDER, items[1].comparison)
        assertEquals("8°", items[1].deltaLabel)
    }

    @Test
    fun `empty favorites produce an empty, non-loading state`() = runTest(mainRule.dispatcher) {
        val vm = createViewModel()
        backgroundScope.launch { vm.state.collect {} }
        advanceUntilIdle()
        assertTrue(vm.state.value.items.isEmpty())
        assertEquals(false, vm.state.value.isLoading)
    }

    @Test
    fun `remove then undo restores the favorite in the same position`() = runTest(mainRule.dispatcher) {
        favorites.seed(ISTANBUL to 20.0, ANKARA to 12.0, updatedAt = clock.now)
        val vm = createViewModel()
        val messages = mutableListOf<FavoritesMessage>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.messages.collect { messages += it } }
        backgroundScope.launch { vm.state.collect {} }
        advanceUntilIdle()

        vm.onEvent(FavoritesEvent.Remove(ISTANBUL.id))
        advanceUntilIdle()
        assertEquals(listOf("Ankara"), vm.state.value.items.map { it.title })

        val removed = (messages.last() as FavoritesMessage.Removed).favorite
        vm.onEvent(FavoritesEvent.UndoRemove(removed))
        advanceUntilIdle()
        assertEquals(listOf("İstanbul", "Ankara"), vm.state.value.items.map { it.title })
    }

    @Test
    fun `selecting a favorite makes it the selected city`() = runTest(mainRule.dispatcher) {
        favorites.seed(ANKARA to 12.0, updatedAt = clock.now)
        val vm = createViewModel()
        vm.onEvent(FavoritesEvent.Select(ANKARA))
        advanceUntilIdle()
        assertEquals(ANKARA, prefs.selected.value)
    }

    @Test
    fun `stale favorites are refreshed automatically on open`() = runTest(mainRule.dispatcher) {
        favorites.seed(ANKARA to 0.0, updatedAt = 0L)
        weather.results[ANKARA.id] = AeroResult.Success(testSnapshot(ANKARA, tempC = 9.0, fetchedAt = clock.now))
        val vm = createViewModel()
        backgroundScope.launch { vm.state.collect {} }
        advanceUntilIdle()
        assertEquals(9.0, favorites.favorites.value.single().lastTempC, 0.0)
        assertEquals("9°", vm.state.value.items.single().temperature)
    }

    @Test
    fun `refresh failures are reported with a count`() = runTest(mainRule.dispatcher) {
        favorites.seed(ISTANBUL to 20.0, ANKARA to 12.0, updatedAt = clock.now)
        weather.failAll = AeroError.NetworkOffline
        val vm = createViewModel()
        val messages = mutableListOf<FavoritesMessage>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.messages.collect { messages += it } }
        advanceUntilIdle()

        vm.onEvent(FavoritesEvent.Refresh)
        advanceUntilIdle()
        assertEquals(FavoritesMessage.PartialRefreshFailure(2), messages.last())
    }
}
