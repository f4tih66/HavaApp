package com.kampplus.hava.presentation.weather

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kampplus.hava.core.config.AeroNetworkConfig
import com.kampplus.hava.core.result.AeroResult
import com.kampplus.hava.core.time.Clock
import com.kampplus.hava.data.local.UserPreferencesStore
import com.kampplus.hava.data.location.LocationProvider
import com.kampplus.hava.data.repository.FavoritesRepository
import com.kampplus.hava.domain.model.CityLocation
import com.kampplus.hava.domain.usecase.CityDashboardDomainBundle
import com.kampplus.hava.domain.usecase.GetCityDashboardUseCase
import com.kampplus.hava.domain.usecase.SearchLocationsUseCase
import com.kampplus.hava.domain.usecase.ToggleFavoriteCityUseCase
import com.kampplus.hava.presentation.mapper.WeatherDomainToUiMapper
import com.kampplus.hava.presentation.model.WeatherUiModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
sealed interface WeatherContent {
    /** İlk açılış: henüz şehir seçilmedi. */
    data object Welcome : WeatherContent
    data object Loading : WeatherContent
    data class Error(val title: String, val message: String, val isRetryable: Boolean) : WeatherContent
    data class Loaded(val model: WeatherUiModel) : WeatherContent
}

@Immutable
data class SearchUiState(
    val query: String = "",
    val results: List<CityLocation> = emptyList(),
    val isSearching: Boolean = false,
    val showNoResults: Boolean = false,
    val errorMessage: String? = null
) {
    val isActive: Boolean get() = query.isNotBlank()
}

@Immutable
data class WeatherUiState(
    val content: WeatherContent = WeatherContent.Loading,
    val isRefreshing: Boolean = false,
    val search: SearchUiState = SearchUiState(),
    val recentCities: List<CityLocation> = emptyList(),
    val isFavorite: Boolean = false,
    val isFavoriteBusy: Boolean = false,
    val useFahrenheit: Boolean = false,
    val isLocating: Boolean = false
)

sealed interface WeatherEvent {
    data class QueryChanged(val query: String) : WeatherEvent
    data class CitySelected(val city: CityLocation) : WeatherEvent
    data object ClearSearch : WeatherEvent
    data object ClearRecentCities : WeatherEvent
    data object Retry : WeatherEvent
    data object Refresh : WeatherEvent
    data object ToggleFavorite : WeatherEvent
    data class UndoFavoriteRemoval(val cityId: String) : WeatherEvent
    data class SetUnit(val useFahrenheit: Boolean) : WeatherEvent
    data object UseMyLocation : WeatherEvent
    data object LocationPermissionDenied : WeatherEvent
    data object ScreenResumed : WeatherEvent
}

/** Tek seferlik kullanıcı bildirimleri (Snackbar). */
sealed interface WeatherMessage {
    data class FavoriteAdded(val cityName: String) : WeatherMessage
    data class FavoriteRemoved(val cityId: String, val cityName: String) : WeatherMessage
    data class Error(val text: String) : WeatherMessage
    data object LocationPermissionDenied : WeatherMessage
}

/**
 * Hava ekranı ViewModel'i (tek yönlü veri akışı).
 * Seçili şehir DataStore'da tutulur: Favoriler ekranından seçim yapıldığında veya uygulama
 * yeniden açıldığında bu ekran otomatik olarak doğru şehri yükler.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class WeatherViewModel @Inject constructor(
    private val getCityDashboard: GetCityDashboardUseCase,
    private val searchLocations: SearchLocationsUseCase,
    private val toggleFavoriteCity: ToggleFavoriteCityUseCase,
    private val favoritesRepository: FavoritesRepository,
    private val preferences: UserPreferencesStore,
    private val locationProvider: LocationProvider,
    private val uiMapper: WeatherDomainToUiMapper,
    private val clock: Clock
) : ViewModel() {

    private val _state = MutableStateFlow(WeatherUiState())
    val state: StateFlow<WeatherUiState> = _state.asStateFlow()

    private val _messages = Channel<WeatherMessage>(Channel.BUFFERED)
    val messages: Flow<WeatherMessage> = _messages.receiveAsFlow()

    private var bundle: CityDashboardDomainBundle? = null
    private var currentCity: CityLocation? = null
    private var fetchJob: Job? = null
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            preferences.useFahrenheitFlow.collect { fahrenheit ->
                _state.update { it.copy(useFahrenheit = fahrenheit) }
                publishBundle()
            }
        }
        viewModelScope.launch {
            preferences.recentCitiesFlow.collect { recent ->
                _state.update { it.copy(recentCities = recent) }
            }
        }
        viewModelScope.launch {
            preferences.selectedCityFlow
                .distinctUntilChanged { old, new -> old?.id == new?.id }
                .collect { city ->
                    if (city == null) {
                        _state.update { it.copy(content = WeatherContent.Welcome) }
                    } else {
                        load(city, forceRefresh = false, showRefreshIndicator = false)
                    }
                }
        }
        viewModelScope.launch {
            // Favori durumu veritabanından gözlemlenir: Favoriler ekranındaki değişiklik buraya anında yansır.
            preferences.selectedCityFlow
                .filterNotNull()
                .map { it.id }
                .distinctUntilChanged()
                .flatMapLatest { favoritesRepository.observeIsFavorite(it) }
                .collect { isFavorite -> _state.update { it.copy(isFavorite = isFavorite) } }
        }
    }

    fun onEvent(event: WeatherEvent) {
        when (event) {
            is WeatherEvent.QueryChanged -> onQueryChanged(event.query)
            is WeatherEvent.CitySelected -> selectCity(event.city, addToRecent = true)
            WeatherEvent.ClearSearch -> clearSearch()
            WeatherEvent.ClearRecentCities -> viewModelScope.launch { preferences.clearRecentCities() }
            WeatherEvent.Retry -> currentCity?.let { load(it, forceRefresh = true, showRefreshIndicator = false) }
            WeatherEvent.Refresh -> currentCity?.let { load(it, forceRefresh = true, showRefreshIndicator = true) }
            WeatherEvent.ToggleFavorite -> toggleFavorite()
            is WeatherEvent.UndoFavoriteRemoval -> {
                // Yalnızca hâlâ aynı şehir açıksa ve favoride değilse geri ekle.
                val state = _state.value
                if (event.cityId == currentCity?.id && !state.isFavorite) toggleFavorite()
            }
            is WeatherEvent.SetUnit -> viewModelScope.launch { preferences.setUseFahrenheit(event.useFahrenheit) }
            WeatherEvent.UseMyLocation -> useMyLocation()
            WeatherEvent.LocationPermissionDenied -> _messages.trySend(WeatherMessage.LocationPermissionDenied)
            WeatherEvent.ScreenResumed -> refreshIfStale()
        }
    }

    private fun selectCity(city: CityLocation, addToRecent: Boolean) {
        clearSearch()
        viewModelScope.launch {
            preferences.setSelectedCity(city)
            if (addToRecent) preferences.addRecentCity(city)
        }
        // Aynı şehir yeniden seçildiyse akış tetiklenmez; veriyi yine de tazele.
        if (city.id == currentCity?.id) load(city, forceRefresh = false, showRefreshIndicator = false)
    }

    private fun load(city: CityLocation, forceRefresh: Boolean, showRefreshIndicator: Boolean) {
        fetchJob?.cancel()
        currentCity = city
        val hasDataForCity = bundle?.snapshot?.city?.id == city.id
        if (!hasDataForCity) bundle = null
        _state.update {
            it.copy(
                content = if (hasDataForCity) it.content else WeatherContent.Loading,
                isRefreshing = showRefreshIndicator && hasDataForCity
            )
        }
        fetchJob = viewModelScope.launch {
            when (val result = getCityDashboard(city, forceRefresh)) {
                is AeroResult.Success -> {
                    bundle = result.data
                    _state.update { it.copy(isRefreshing = false) }
                    publishBundle()
                }
                is AeroResult.Failure -> {
                    val error = result.error
                    if (hasDataForCity) {
                        // Ekrandaki veri korunur; yalnızca bilgilendirme gösterilir.
                        _state.update { it.copy(isRefreshing = false) }
                        _messages.send(WeatherMessage.Error(error.userMessage))
                    } else {
                        _state.update {
                            it.copy(
                                isRefreshing = false,
                                content = WeatherContent.Error(error.userTitle, error.userMessage, error.isRetryable)
                            )
                        }
                    }
                }
            }
        }
    }

    private fun publishBundle() {
        val current = bundle ?: return
        _state.update {
            it.copy(content = WeatherContent.Loaded(uiMapper.mapBundleToUiModel(current, it.useFahrenheit)))
        }
    }

    private fun refreshIfStale() {
        val city = currentCity ?: return
        val fetchedAt = bundle?.snapshot?.fetchedAtEpochMs ?: return
        val isStale = clock.nowMs() - fetchedAt > AeroNetworkConfig.CACHE_TTL_MS
        val isOffline = bundle?.snapshot?.isOfflineData == true
        if ((isStale || isOffline) && fetchJob?.isActive != true) {
            load(city, forceRefresh = false, showRefreshIndicator = false)
        }
    }

    private fun onQueryChanged(query: String) {
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < AeroNetworkConfig.MIN_SEARCH_QUERY_LENGTH) {
            _state.update { it.copy(search = SearchUiState(query = query)) }
            return
        }
        _state.update { it.copy(search = it.search.copy(query = query, isSearching = true, showNoResults = false, errorMessage = null)) }
        searchJob = viewModelScope.launch {
            delay(AeroNetworkConfig.SEARCH_DEBOUNCE_MS)
            val newSearch = when (val result = searchLocations(trimmed)) {
                is AeroResult.Success -> SearchUiState(
                    query = query,
                    results = result.data,
                    showNoResults = result.data.isEmpty()
                )
                is AeroResult.Failure -> SearchUiState(query = query, errorMessage = result.error.userMessage)
            }
            // Arama sonucu yalnızca arama panelini etkiler; ekrandaki hava verisi korunur.
            _state.update { it.copy(search = newSearch) }
        }
    }

    private fun clearSearch() {
        searchJob?.cancel()
        _state.update { it.copy(search = SearchUiState()) }
    }

    private fun toggleFavorite() {
        val snapshot = bundle?.snapshot ?: return
        if (_state.value.isFavoriteBusy) return
        _state.update { it.copy(isFavoriteBusy = true) }
        viewModelScope.launch {
            val message = when (val result = toggleFavoriteCity(snapshot)) {
                is AeroResult.Success ->
                    if (result.data) WeatherMessage.FavoriteAdded(snapshot.city.name)
                    else WeatherMessage.FavoriteRemoved(snapshot.city.id, snapshot.city.name)
                is AeroResult.Failure -> WeatherMessage.Error(result.error.userMessage)
            }
            _state.update { it.copy(isFavoriteBusy = false) }
            _messages.send(message)
        }
    }

    private fun useMyLocation() {
        if (_state.value.isLocating) return
        _state.update { it.copy(isLocating = true) }
        viewModelScope.launch {
            val result = locationProvider.currentCity()
            _state.update { it.copy(isLocating = false) }
            when (result) {
                is AeroResult.Success -> selectCity(result.data, addToRecent = false)
                is AeroResult.Failure -> _messages.send(WeatherMessage.Error(result.error.userMessage))
            }
        }
    }
}
