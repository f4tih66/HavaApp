package com.kampplus.hava.presentation.favorites

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kampplus.hava.core.result.AeroResult
import com.kampplus.hava.core.time.Clock
import com.kampplus.hava.data.local.UserPreferencesStore
import com.kampplus.hava.data.repository.FavoritesRepository
import com.kampplus.hava.data.repository.WeatherRepository
import com.kampplus.hava.domain.model.CityLocation
import com.kampplus.hava.domain.model.FavoriteCity
import com.kampplus.hava.domain.usecase.RefreshFavoritesWeatherUseCase
import com.kampplus.hava.presentation.mapper.WeatherDomainToUiMapper
import com.kampplus.hava.presentation.model.FavoriteItemUiModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class FavoritesUiState(
    val isLoading: Boolean = true,
    val items: List<FavoriteItemUiModel> = emptyList(),
    val isRefreshing: Boolean = false
)

sealed interface FavoritesEvent {
    data class Select(val city: CityLocation) : FavoritesEvent
    data class Remove(val cityId: String) : FavoritesEvent
    data class UndoRemove(val favorite: FavoriteCity) : FavoritesEvent
    data object Refresh : FavoritesEvent
}

sealed interface FavoritesMessage {
    data class Removed(val favorite: FavoriteCity) : FavoritesMessage
    data class PartialRefreshFailure(val failedCount: Int) : FavoritesMessage
    data class Error(val text: String) : FavoritesMessage
}

/**
 * Favoriler ekranı. Liste doğrudan Room Flow'undan beslenir; ekleme/çıkarma her ekrana anında yansır.
 * Ekran açıldığında 15 dakikadan eski favori verileri arka planda tazelenir.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class FavoritesViewModel @Inject constructor(
    private val favoritesRepository: FavoritesRepository,
    private val weatherRepository: WeatherRepository,
    private val refreshFavoritesWeather: RefreshFavoritesWeatherUseCase,
    private val preferences: UserPreferencesStore,
    private val uiMapper: WeatherDomainToUiMapper,
    private val clock: Clock
) : ViewModel() {

    private val isRefreshing = MutableStateFlow(false)
    private val _messages = Channel<FavoritesMessage>(Channel.BUFFERED)
    val messages: Flow<FavoritesMessage> = _messages.receiveAsFlow()
    private var refreshJob: Job? = null

    /** Karşılaştırma için seçili şehrin sıcaklığı (favorideyse favori kaydından, değilse önbellekten). */
    private val baseTemperature: Flow<Double?> = preferences.selectedCityFlow.flatMapLatest { city ->
        if (city == null) flowOf(null) else flow {
            val result = weatherRepository.getWeatherSnapshot(city)
            emit((result as? AeroResult.Success)?.data?.currentTempC)
        }
    }

    val state: StateFlow<FavoritesUiState> = combine(
        favoritesRepository.observeFavorites(),
        preferences.selectedCityFlow,
        preferences.useFahrenheitFlow,
        baseTemperature,
        isRefreshing
    ) { favorites, selected, fahrenheit, baseTemp, refreshing ->
        val effectiveBase = favorites.firstOrNull { it.city.id == selected?.id }?.lastTempC ?: baseTemp
        FavoritesUiState(
            isLoading = false,
            items = favorites.map { uiMapper.mapFavoriteToUi(it, selected, effectiveBase, fahrenheit) },
            isRefreshing = refreshing
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FavoritesUiState())

    init {
        viewModelScope.launch {
            val favorites = favoritesRepository.observeFavorites().first()
            val hasStale = favorites.any { clock.nowMs() - it.updatedAtEpochMs > STALE_AFTER_MS }
            if (hasStale) refresh(force = false)
        }
    }

    fun onEvent(event: FavoritesEvent) {
        when (event) {
            is FavoritesEvent.Select -> viewModelScope.launch { preferences.setSelectedCity(event.city) }
            is FavoritesEvent.Remove -> viewModelScope.launch {
                when (val result = favoritesRepository.removeFavorite(event.cityId)) {
                    is AeroResult.Success -> result.data?.let { _messages.send(FavoritesMessage.Removed(it)) }
                    is AeroResult.Failure -> _messages.send(FavoritesMessage.Error(result.error.userMessage))
                }
            }
            is FavoritesEvent.UndoRemove -> viewModelScope.launch {
                val result = favoritesRepository.restoreFavorite(event.favorite)
                if (result is AeroResult.Failure) _messages.send(FavoritesMessage.Error(result.error.userMessage))
            }
            FavoritesEvent.Refresh -> refresh(force = true)
        }
    }

    private fun refresh(force: Boolean) {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            isRefreshing.value = true
            val failed = refreshFavoritesWeather(forceRefresh = force)
            isRefreshing.value = false
            if (failed > 0) _messages.send(FavoritesMessage.PartialRefreshFailure(failed))
        }
    }

    private companion object {
        const val STALE_AFTER_MS = 15 * 60 * 1_000L
    }
}
