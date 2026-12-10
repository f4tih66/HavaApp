package com.kampplus.hava.domain.usecase

import com.kampplus.hava.core.config.AeroNetworkConfig
import com.kampplus.hava.core.result.AeroResult
import com.kampplus.hava.data.repository.FavoritesRepository
import com.kampplus.hava.data.repository.GeocodingRepository
import com.kampplus.hava.data.repository.WeatherRepository
import com.kampplus.hava.domain.advisor.OutfitAdvisor
import com.kampplus.hava.domain.model.ActivityScoreDomainModel
import com.kampplus.hava.domain.model.CityLocation
import com.kampplus.hava.domain.model.OutfitAdviceDomainModel
import com.kampplus.hava.domain.model.WeatherDomainSnapshot
import com.kampplus.hava.domain.scorer.ActivityScorer
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import javax.inject.Inject

data class CityDashboardDomainBundle(
    val snapshot: WeatherDomainSnapshot,
    val outfitAdvice: OutfitAdviceDomainModel,
    val activityScores: List<ActivityScoreDomainModel>
)

class EvaluateActivityScoresUseCase @Inject constructor(
    private val scorers: Set<@JvmSuppressWildcards ActivityScorer>
) {
    operator fun invoke(snapshot: WeatherDomainSnapshot): List<ActivityScoreDomainModel> {
        return scorers
            .sortedBy { it.displayOrder }
            .map { scorer -> scorer.evaluate(snapshot) }
    }
}

/**
 * Bir şehrin panosunu (hava + kombin + aktivite skorları) hazırlar.
 * Şehir favorilerdeyse favorideki son hava özeti de güncellenir; böylece favoriler listesi taze kalır.
 */
class GetCityDashboardUseCase @Inject constructor(
    private val weatherRepository: WeatherRepository,
    private val favoritesRepository: FavoritesRepository,
    private val outfitAdvisor: OutfitAdvisor,
    private val evaluateActivityScoresUseCase: EvaluateActivityScoresUseCase
) {
    suspend operator fun invoke(city: CityLocation, forceRefresh: Boolean = false): AeroResult<CityDashboardDomainBundle> {
        return when (val res = weatherRepository.getWeatherSnapshot(city, forceRefresh)) {
            is AeroResult.Failure -> res
            is AeroResult.Success -> {
                val snapshot = res.data
                if (favoritesRepository.observeIsFavorite(city.id).first()) {
                    favoritesRepository.updateFavoriteWeather(snapshot)
                }
                AeroResult.Success(
                    CityDashboardDomainBundle(
                        snapshot = snapshot,
                        outfitAdvice = outfitAdvisor.advise(snapshot),
                        activityScores = evaluateActivityScoresUseCase(snapshot)
                    )
                )
            }
        }
    }
}

class SearchLocationsUseCase @Inject constructor(
    private val geocodingRepository: GeocodingRepository
) {
    suspend operator fun invoke(rawQuery: String): AeroResult<List<CityLocation>> {
        val cleaned = rawQuery.trim()
        if (cleaned.length < AeroNetworkConfig.MIN_SEARCH_QUERY_LENGTH) {
            return AeroResult.Success(emptyList())
        }
        return geocodingRepository.searchCities(cleaned)
    }
}

class ToggleFavoriteCityUseCase @Inject constructor(
    private val favoritesRepository: FavoritesRepository
) {
    suspend operator fun invoke(snapshot: WeatherDomainSnapshot): AeroResult<Boolean> =
        favoritesRepository.toggleFavorite(snapshot)
}

/**
 * Tüm favorilerin hava özetini en fazla 3 eşzamanlı istekle yeniler.
 * @return yenilenemeyen favori sayısı
 */
class RefreshFavoritesWeatherUseCase @Inject constructor(
    private val favoritesRepository: FavoritesRepository,
    private val weatherRepository: WeatherRepository
) {
    suspend operator fun invoke(forceRefresh: Boolean): Int = coroutineScope {
        val favorites = favoritesRepository.observeFavorites().first()
        val gate = Semaphore(MAX_PARALLEL_REQUESTS)
        favorites.map { favorite ->
            async {
                gate.withPermit {
                    when (val res = weatherRepository.getWeatherSnapshot(favorite.city, forceRefresh)) {
                        is AeroResult.Success -> {
                            if (res.data.isOfflineData) {
                                1
                            } else {
                                favoritesRepository.updateFavoriteWeather(res.data)
                                0
                            }
                        }
                        is AeroResult.Failure -> 1
                    }
                }
            }
        }.awaitAll().sum()
    }

    private companion object {
        const val MAX_PARALLEL_REQUESTS = 3
    }
}
