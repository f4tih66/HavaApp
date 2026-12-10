package com.kampplus.hava.data.remote.datasource

import com.kampplus.hava.core.config.AeroNetworkConfig
import com.kampplus.hava.core.network.ExponentialBackoffExecutor
import com.kampplus.hava.core.result.AeroError
import com.kampplus.hava.core.result.AeroResult
import com.kampplus.hava.core.result.runCatchingAero
import com.kampplus.hava.core.security.InputSanitizer
import com.kampplus.hava.data.remote.api.AirQualityRetrofitApi
import com.kampplus.hava.data.remote.api.ForecastRetrofitApi
import com.kampplus.hava.data.remote.api.GeocodingRetrofitApi
import com.kampplus.hava.data.remote.dto.AirQualityResponseDto
import com.kampplus.hava.data.remote.dto.ForecastResponseDto
import com.kampplus.hava.data.remote.dto.GeocodingResponseDto
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

interface WeatherDataSource {
    suspend fun fetchForecast(latitude: Double, longitude: Double): AeroResult<ForecastResponseDto>
}

interface AirQualityDataSource {
    suspend fun fetchAirQuality(latitude: Double, longitude: Double): AeroResult<AirQualityResponseDto>
}

interface GeocodingDataSource {
    suspend fun searchLocations(query: String): AeroResult<GeocodingResponseDto>
}

class RemoteWeatherDataSource @Inject constructor(
    private val api: ForecastRetrofitApi,
    private val sanitizer: InputSanitizer
) : WeatherDataSource {
    override suspend fun fetchForecast(latitude: Double, longitude: Double): AeroResult<ForecastResponseDto> {
        // Koordinat sınır doğrulaması ve 2 ondalık basamağa (Coarse) yuvarlama
        if (!sanitizer.isValidCoordinate(latitude, longitude)) {
            return AeroResult.Failure(AeroError.InvalidInput)
        }
        val coarseLat = sanitizer.obfuscateCoordinateToCoarse(latitude)
        val coarseLon = sanitizer.obfuscateCoordinateToCoarse(longitude)

        return runCatchingAero {
            withTimeout(AeroNetworkConfig.CALL_TIMEOUT_MS) {
                ExponentialBackoffExecutor.executeWithRetry {
                    api.getForecast(latitude = coarseLat, longitude = coarseLon)
                }
            }
        }
    }
}

class RemoteAirQualityDataSource @Inject constructor(
    private val api: AirQualityRetrofitApi,
    private val sanitizer: InputSanitizer
) : AirQualityDataSource {
    override suspend fun fetchAirQuality(latitude: Double, longitude: Double): AeroResult<AirQualityResponseDto> {
        if (!sanitizer.isValidCoordinate(latitude, longitude)) {
            return AeroResult.Failure(AeroError.InvalidInput)
        }
        val coarseLat = sanitizer.obfuscateCoordinateToCoarse(latitude)
        val coarseLon = sanitizer.obfuscateCoordinateToCoarse(longitude)

        return runCatchingAero {
            withTimeout(AeroNetworkConfig.SEARCH_TIMEOUT_MS) {
                api.getAirQuality(latitude = coarseLat, longitude = coarseLon)
            }
        }
    }
}

class RemoteGeocodingDataSource @Inject constructor(
    private val api: GeocodingRetrofitApi,
    private val sanitizer: InputSanitizer
) : GeocodingDataSource {
    override suspend fun searchLocations(query: String): AeroResult<GeocodingResponseDto> {
        // Ham string birleştirme yasak; whitelist doğrulamasından geçen sorgu Retrofit @Query ile encode edilir
        return when (val validated = sanitizer.validateAndSanitizeSearchQuery(query)) {
            InputSanitizer.QueryValidationResult.TooShort ->
                AeroResult.Success(GeocodingResponseDto(emptyList()))
            InputSanitizer.QueryValidationResult.RejectedCharacters ->
                AeroResult.Failure(AeroError.InvalidInput)
            is InputSanitizer.QueryValidationResult.Valid -> runCatchingAero {
                withTimeout(AeroNetworkConfig.SEARCH_TIMEOUT_MS) {
                    ExponentialBackoffExecutor.executeWithRetry {
                        api.searchLocations(query = validated.sanitizedQuery)
                    }
                }
            }
        }
    }
}
