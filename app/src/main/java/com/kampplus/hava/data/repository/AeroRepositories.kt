package com.kampplus.hava.data.repository

import com.kampplus.hava.core.config.AeroNetworkConfig
import com.kampplus.hava.core.result.AeroError
import com.kampplus.hava.core.result.AeroResult
import com.kampplus.hava.core.time.Clock
import com.kampplus.hava.data.local.FavoriteCityDao
import com.kampplus.hava.data.local.FavoriteCityEntity
import com.kampplus.hava.data.local.WeatherCacheDao
import com.kampplus.hava.data.local.WeatherCacheEntity
import com.kampplus.hava.data.mapper.WeatherDtoToDomainMapper
import com.kampplus.hava.data.remote.datasource.AirQualityDataSource
import com.kampplus.hava.data.remote.datasource.GeocodingDataSource
import com.kampplus.hava.data.remote.datasource.WeatherDataSource
import com.kampplus.hava.data.remote.dto.AirQualityResponseDto
import com.kampplus.hava.data.remote.dto.ForecastResponseDto
import com.kampplus.hava.domain.model.CityLocation
import com.kampplus.hava.domain.model.FavoriteCity
import com.kampplus.hava.domain.model.WeatherDomainSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

interface WeatherRepository {
    suspend fun getWeatherSnapshot(city: CityLocation, forceRefresh: Boolean = false): AeroResult<WeatherDomainSnapshot>
}

interface GeocodingRepository {
    suspend fun searchCities(query: String): AeroResult<List<CityLocation>>
}

interface FavoritesRepository {
    fun observeFavorites(): Flow<List<FavoriteCity>>
    fun observeIsFavorite(cityId: String): Flow<Boolean>

    /** @return işlem sonrası durum: true = favoride */
    suspend fun toggleFavorite(snapshot: WeatherDomainSnapshot): AeroResult<Boolean>
    suspend fun removeFavorite(cityId: String): AeroResult<FavoriteCity?>
    suspend fun restoreFavorite(favorite: FavoriteCity): AeroResult<Unit>
    suspend fun updateFavoriteWeather(snapshot: WeatherDomainSnapshot): AeroResult<Unit>
}

/**
 * Hava verisi deposu:
 * 1. 5 dk TTL'li bellek içi önbellek (hızlı şehir geçişlerinde gereksiz istek atılmaz).
 * 2. Başarılı her yanıt Room'a yazılır; ağ yoksa/zaman aşımında son 24 saatlik veri "çevrimdışı" olarak gösterilir.
 * 3. Hava kalitesi isteğe bağlıdır: başarısız olması hava durumunu engellemez.
 */
@Singleton
class WeatherRepositoryImpl @Inject constructor(
    private val weatherDataSource: WeatherDataSource,
    private val airQualityDataSource: AirQualityDataSource,
    private val mapper: WeatherDtoToDomainMapper,
    private val cacheDao: WeatherCacheDao,
    private val json: Json,
    private val clock: Clock
) : WeatherRepository {

    private data class CacheEntry(val snapshot: WeatherDomainSnapshot, val timestampMs: Long)

    private val memoryCache = ConcurrentHashMap<String, CacheEntry>()

    override suspend fun getWeatherSnapshot(
        city: CityLocation,
        forceRefresh: Boolean
    ): AeroResult<WeatherDomainSnapshot> = coroutineScope {
        val now = clock.nowMs()
        if (!forceRefresh) {
            memoryCache[city.id]
                ?.takeIf { now - it.timestampMs < AeroNetworkConfig.CACHE_TTL_MS }
                ?.let { return@coroutineScope AeroResult.Success(it.snapshot) }
        }

        val weatherDeferred = async { weatherDataSource.fetchForecast(city.latitude, city.longitude) }
        val airDeferred = async { airQualityDataSource.fetchAirQuality(city.latitude, city.longitude) }

        when (val weatherResult = weatherDeferred.await()) {
            is AeroResult.Failure -> {
                airDeferred.cancel()
                loadOfflineSnapshot(city, weatherResult.error) ?: weatherResult
            }
            is AeroResult.Success -> {
                val airDto = (airDeferred.await() as? AeroResult.Success)?.data
                val snapshot = mapper.mapToDomainSnapshot(
                    city = city,
                    forecastDto = weatherResult.data,
                    airDto = airDto,
                    fetchedAtEpochMs = now
                )
                memoryCache[city.id] = CacheEntry(snapshot, now)
                persist(city.id, weatherResult.data, airDto, now)
                AeroResult.Success(snapshot)
            }
        }
    }

    private suspend fun persist(cityId: String, forecast: ForecastResponseDto, air: AirQualityResponseDto?, now: Long) {
        try {
            cacheDao.upsert(
                WeatherCacheEntity(
                    cityId = cityId,
                    forecastJson = json.encodeToString(ForecastResponseDto.serializer(), forecast),
                    airQualityJson = air?.let { json.encodeToString(AirQualityResponseDto.serializer(), it) },
                    fetchedAtEpochMs = now
                )
            )
            cacheDao.deleteOlderThan(now - OFFLINE_MAX_AGE_MS)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            // Önbellek yazılamaması kullanıcı akışını bozmamalı.
        }
    }

    private suspend fun loadOfflineSnapshot(city: CityLocation, error: AeroError): AeroResult<WeatherDomainSnapshot>? {
        if (!error.isRetryable) return null
        return try {
            val entity = cacheDao.get(city.id) ?: return null
            if (clock.nowMs() - entity.fetchedAtEpochMs > OFFLINE_MAX_AGE_MS) return null
            val forecast = json.decodeFromString(ForecastResponseDto.serializer(), entity.forecastJson)
            val air = entity.airQualityJson?.let { json.decodeFromString(AirQualityResponseDto.serializer(), it) }
            AeroResult.Success(
                mapper.mapToDomainSnapshot(
                    city = city,
                    forecastDto = forecast,
                    airDto = air,
                    fetchedAtEpochMs = entity.fetchedAtEpochMs,
                    isOfflineData = true,
                    nowLocalIsoOverride = nowInZone(forecast.timezone)
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            null
        }
    }

    private fun nowInZone(timezone: String?): String? = runCatching {
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
            .withZone(ZoneId.of(timezone ?: "UTC"))
            .format(Instant.ofEpochMilli(clock.nowMs()))
    }.getOrNull()

    private companion object {
        const val OFFLINE_MAX_AGE_MS = 24 * 60 * 60 * 1_000L
    }
}

@Singleton
class GeocodingRepositoryImpl @Inject constructor(
    private val geocodingDataSource: GeocodingDataSource,
    private val mapper: WeatherDtoToDomainMapper
) : GeocodingRepository {

    override suspend fun searchCities(query: String): AeroResult<List<CityLocation>> {
        return when (val res = geocodingDataSource.searchLocations(query)) {
            is AeroResult.Failure -> res
            is AeroResult.Success -> AeroResult.Success(
                res.data.results.orEmpty()
                    .mapNotNull { mapper.mapGeocodingDtoToDomain(it) }
                    .distinctBy { it.id }
            )
        }
    }
}

/**
 * Favori deposu. Tüm eşleştirmeler birebir şehir kimliği ile yapılır; Room Flow'ları sayesinde
 * bir ekranda yapılan değişiklik diğer tüm ekranlara anında yansır.
 */
@Singleton
class FavoritesRepositoryImpl @Inject constructor(
    private val dao: FavoriteCityDao,
    private val clock: Clock
) : FavoritesRepository {

    override fun observeFavorites(): Flow<List<FavoriteCity>> =
        dao.observeAll()
            .map { list -> list.map { it.toDomain() } }
            .catch { emit(emptyList()) }

    override fun observeIsFavorite(cityId: String): Flow<Boolean> =
        dao.observeExists(cityId).catch { emit(false) }

    override suspend fun toggleFavorite(snapshot: WeatherDomainSnapshot): AeroResult<Boolean> = storage("Favori güncellenemedi.") {
        val now = clock.nowMs()
        val city = snapshot.city
        dao.toggle(
            FavoriteCityEntity(
                id = city.id,
                name = city.name,
                admin1 = city.admin1,
                country = city.country,
                latitude = city.latitude,
                longitude = city.longitude,
                lastKnownTempC = snapshot.currentTempC,
                lastKnownFeelsLikeC = snapshot.feelsLikeC,
                lastWeatherCode = snapshot.weatherCode,
                lastRainProbPercent = snapshot.maxRainProbNext12h,
                addedAtEpochMs = now,
                updatedAtEpochMs = snapshot.fetchedAtEpochMs.takeIf { it > 0 } ?: now
            )
        )
    }

    override suspend fun removeFavorite(cityId: String): AeroResult<FavoriteCity?> = storage("Favori silinemedi.") {
        val existing = dao.getById(cityId)
        dao.deleteById(cityId)
        existing?.toDomain()
    }

    override suspend fun restoreFavorite(favorite: FavoriteCity): AeroResult<Unit> = storage("Favori geri alınamadı.") {
        dao.insertIfAbsent(favorite.toEntity())
        Unit
    }

    override suspend fun updateFavoriteWeather(snapshot: WeatherDomainSnapshot): AeroResult<Unit> = storage("Favori güncellenemedi.") {
        // Çevrimdışı (eski) veri favorinin "son güncelleme" zamanını ilerletmemeli.
        if (!snapshot.isOfflineData) {
            dao.updateWeather(
                cityId = snapshot.city.id,
                tempC = snapshot.currentTempC,
                feelsLikeC = snapshot.feelsLikeC,
                weatherCode = snapshot.weatherCode,
                rainProb = snapshot.maxRainProbNext12h,
                updatedAt = snapshot.fetchedAtEpochMs.takeIf { it > 0 } ?: clock.nowMs()
            )
        }
        Unit
    }

    private suspend fun <T> storage(message: String, block: suspend () -> T): AeroResult<T> = try {
        AeroResult.Success(block())
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: Exception) {
        AeroResult.Failure(AeroError.StorageError(message))
    }

    private fun FavoriteCityEntity.toDomain() = FavoriteCity(
        city = CityLocation(id, name, admin1, country, latitude, longitude),
        lastTempC = lastKnownTempC,
        lastFeelsLikeC = lastKnownFeelsLikeC,
        lastWeatherCode = lastWeatherCode,
        lastRainProbability = lastRainProbPercent,
        addedAtEpochMs = addedAtEpochMs,
        updatedAtEpochMs = updatedAtEpochMs
    )

    private fun FavoriteCity.toEntity() = FavoriteCityEntity(
        id = city.id,
        name = city.name,
        admin1 = city.admin1,
        country = city.country,
        latitude = city.latitude,
        longitude = city.longitude,
        lastKnownTempC = lastTempC,
        lastKnownFeelsLikeC = lastFeelsLikeC,
        lastWeatherCode = lastWeatherCode,
        lastRainProbPercent = lastRainProbability,
        addedAtEpochMs = addedAtEpochMs,
        updatedAtEpochMs = updatedAtEpochMs
    )
}
