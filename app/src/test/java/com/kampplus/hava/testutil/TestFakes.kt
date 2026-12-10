package com.kampplus.hava.testutil

import com.kampplus.hava.core.result.AeroError
import com.kampplus.hava.core.result.AeroResult
import com.kampplus.hava.core.time.Clock
import com.kampplus.hava.data.local.UserPreferencesStore
import com.kampplus.hava.data.location.LocationProvider
import com.kampplus.hava.data.repository.FavoritesRepository
import com.kampplus.hava.data.repository.GeocodingRepository
import com.kampplus.hava.data.repository.WeatherRepository
import com.kampplus.hava.domain.model.AirQualityDomainModel
import com.kampplus.hava.domain.model.CityIdFactory
import com.kampplus.hava.domain.model.CityLocation
import com.kampplus.hava.domain.model.DailyWeatherPoint
import com.kampplus.hava.domain.model.FavoriteCity
import com.kampplus.hava.domain.model.HourlyWeatherPoint
import com.kampplus.hava.domain.model.WeatherDomainSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class FakeClock(var now: Long = 1_765_000_000_000L) : Clock {
    override fun nowMs(): Long = now
}

fun testCity(name: String, lat: Double, lon: Double, admin1: String = name, country: String = "Türkiye") =
    CityLocation(CityIdFactory.create(name, lat, lon), name, admin1, country, lat, lon)

val ISTANBUL = testCity("İstanbul", 41.01, 28.95)
val ANKARA = testCity("Ankara", 39.92, 32.85)
val KADIKOY = testCity("Kadıköy", 40.99, 29.03, admin1 = "İstanbul")
val USKUDAR = testCity("Üsküdar", 41.02, 29.02, admin1 = "İstanbul")

fun testSnapshot(
    city: CityLocation,
    tempC: Double = 20.0,
    fetchedAt: Long = 1_765_000_000_000L,
    isOffline: Boolean = false
) = WeatherDomainSnapshot(
    city = city,
    timezoneId = "Europe/Istanbul",
    localTimeFormatted = "14:00",
    currentTempC = tempC,
    feelsLikeC = tempC - 1,
    humidityPercent = 55,
    windSpeedKmh = 10.0,
    currentPrecipitationMm = 0.0,
    weatherCode = 1,
    isDaylight = true,
    next48Hours = (0 until 48).map { h ->
        HourlyWeatherPoint("2026-12-10T%02d:00".format(h % 24), tempC, tempC - 1, 10, 1, isDay = h % 24 in 7..17)
    },
    next7Days = (0 until 7).map { d ->
        DailyWeatherPoint(
            isoDate = "2026-12-%02d".format(10 + d),
            weatherCode = 2,
            maxTempC = tempC + 3,
            minTempC = tempC - 4,
            uvIndexMax = 3.0,
            precipitationSumMm = 0.0,
            maxRainProbability = 20,
            maxWindSpeedKmh = 15.0,
            sunriseIso = "2026-12-%02dT07:20".format(10 + d),
            sunsetIso = "2026-12-%02dT16:40".format(10 + d)
        )
    },
    airQuality = AirQualityDomainModel(30, 7.0, 15.0, 2.0, 2.5),
    fetchedAtEpochMs = fetchedAt,
    isOfflineData = isOffline
)

class FakeWeatherRepository : WeatherRepository {
    /** Şehir kimliğine göre özel sonuç; yoksa [testSnapshot] döner. */
    val results = mutableMapOf<String, AeroResult<WeatherDomainSnapshot>>()
    var defaultTemp = 20.0
    var failAll: AeroError? = null
    val requests = mutableListOf<Pair<String, Boolean>>()

    override suspend fun getWeatherSnapshot(city: CityLocation, forceRefresh: Boolean): AeroResult<WeatherDomainSnapshot> {
        requests += city.id to forceRefresh
        failAll?.let { return AeroResult.Failure(it) }
        return results[city.id] ?: AeroResult.Success(testSnapshot(city, defaultTemp))
    }
}

class FakeGeocodingRepository : GeocodingRepository {
    var result: AeroResult<List<CityLocation>> = AeroResult.Success(emptyList())
    val queries = mutableListOf<String>()

    override suspend fun searchCities(query: String): AeroResult<List<CityLocation>> {
        queries += query
        return result
    }
}

/** Bellek içi, Room davranışını taklit eden favori deposu (birebir kimlik eşleşmesi). */
class FakeFavoritesRepository(private val clock: Clock = FakeClock()) : FavoritesRepository {
    val favorites = MutableStateFlow<List<FavoriteCity>>(emptyList())
    var failWrites = false

    override fun observeFavorites(): Flow<List<FavoriteCity>> = favorites

    override fun observeIsFavorite(cityId: String): Flow<Boolean> =
        favorites.map { list -> list.any { it.city.id == cityId } }.distinctUntilChanged()

    override suspend fun toggleFavorite(snapshot: WeatherDomainSnapshot): AeroResult<Boolean> {
        if (failWrites) return AeroResult.Failure(AeroError.StorageError())
        val exists = favorites.value.any { it.city.id == snapshot.city.id }
        favorites.update { list ->
            if (exists) list.filterNot { it.city.id == snapshot.city.id }
            else list + FavoriteCity(
                snapshot.city, snapshot.currentTempC, snapshot.feelsLikeC, snapshot.weatherCode,
                snapshot.maxRainProbNext12h, clock.nowMs(), snapshot.fetchedAtEpochMs
            )
        }
        return AeroResult.Success(!exists)
    }

    override suspend fun removeFavorite(cityId: String): AeroResult<FavoriteCity?> {
        if (failWrites) return AeroResult.Failure(AeroError.StorageError())
        val existing = favorites.value.firstOrNull { it.city.id == cityId }
        favorites.update { list -> list.filterNot { it.city.id == cityId } }
        return AeroResult.Success(existing)
    }

    override suspend fun restoreFavorite(favorite: FavoriteCity): AeroResult<Unit> {
        if (favorites.value.none { it.city.id == favorite.city.id }) {
            favorites.update { (it + favorite).sortedBy { f -> f.addedAtEpochMs } }
        }
        return AeroResult.Success(Unit)
    }

    override suspend fun updateFavoriteWeather(snapshot: WeatherDomainSnapshot): AeroResult<Unit> {
        if (snapshot.isOfflineData) return AeroResult.Success(Unit)
        favorites.update { list ->
            list.map {
                if (it.city.id == snapshot.city.id) {
                    it.copy(lastTempC = snapshot.currentTempC, updatedAtEpochMs = snapshot.fetchedAtEpochMs)
                } else it
            }
        }
        return AeroResult.Success(Unit)
    }

    fun seed(vararg items: Pair<CityLocation, Double>, updatedAt: Long = 0L) {
        favorites.value = items.mapIndexed { index, (city, temp) ->
            FavoriteCity(city, temp, temp, 1, 10, addedAtEpochMs = index.toLong(), updatedAtEpochMs = updatedAt)
        }
    }
}

class FakePreferencesStore(initialCity: CityLocation? = null) : UserPreferencesStore {
    val fahrenheit = MutableStateFlow(false)
    val selected = MutableStateFlow(initialCity)
    val recent = MutableStateFlow<List<CityLocation>>(emptyList())

    override val useFahrenheitFlow: Flow<Boolean> = fahrenheit
    override val selectedCityFlow: Flow<CityLocation?> = selected
    override val recentCitiesFlow: Flow<List<CityLocation>> = recent

    override suspend fun setUseFahrenheit(useFahrenheit: Boolean) { fahrenheit.value = useFahrenheit }
    override suspend fun setSelectedCity(city: CityLocation) { selected.value = city }
    override suspend fun addRecentCity(city: CityLocation) {
        recent.value = (listOf(city) + recent.value.filterNot { it.id == city.id }).take(5)
    }
    override suspend fun clearRecentCities() { recent.value = emptyList() }
}

class FakeLocationProvider : LocationProvider {
    var permission = true
    var result: AeroResult<CityLocation> = AeroResult.Success(ANKARA)
    override fun hasPermission(): Boolean = permission
    override suspend fun currentCity(): AeroResult<CityLocation> = result
}
