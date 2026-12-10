package com.kampplus.hava.data.remote.api

import com.kampplus.hava.core.config.AeroNetworkConfig
import com.kampplus.hava.data.remote.dto.AirQualityResponseDto
import com.kampplus.hava.data.remote.dto.ForecastResponseDto
import com.kampplus.hava.data.remote.dto.GeocodingResponseDto
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * Interface Segregation Principle (ISP) Düzeltmesi:
 * Tek bir "God Interface" yerine her alt alan adı (baseUrl) ve sorumluluk için
 * bağımsız Retrofit arayüzleri tanımlanmıştır.
 */
interface ForecastRetrofitApi {
    @GET("v1/forecast")
    suspend fun getForecast(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("current") current: String = "temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,weather_code,wind_speed_10m",
        @Query("hourly") hourly: String = "temperature_2m,apparent_temperature,precipitation_probability,weather_code,is_day",
        @Query("daily") daily: String = "weather_code,temperature_2m_max,temperature_2m_min,uv_index_max,precipitation_sum,precipitation_probability_max,wind_speed_10m_max,sunrise,sunset",
        @Query("timezone") timezone: String = "auto"
    ): ForecastResponseDto
}

interface AirQualityRetrofitApi {
    @GET("v1/air-quality")
    suspend fun getAirQuality(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("current") current: String = "european_aqi,pm10,pm2_5,dust,uv_index",
        @Query("timezone") timezone: String = "auto"
    ): AirQualityResponseDto
}

interface GeocodingRetrofitApi {
    @GET("v1/search")
    suspend fun searchLocations(
        @Query("name") query: String,
        @Query("count") count: Int = AeroNetworkConfig.GEOCODING_MAX_RESULTS,
        @Query("language") language: String = AeroNetworkConfig.DEFAULT_LANGUAGE
    ): GeocodingResponseDto
}
