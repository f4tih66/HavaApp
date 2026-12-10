package com.kampplus.hava.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ForecastResponseDto(
    @SerialName("timezone") val timezone: String? = "UTC",
    @SerialName("current") val current: CurrentWeatherDto? = null,
    @SerialName("hourly") val hourly: HourlyWeatherDto? = null,
    @SerialName("daily") val daily: DailyWeatherDto? = null
)

@Serializable
data class CurrentWeatherDto(
    @SerialName("time") val time: String? = null,
    @SerialName("temperature_2m") val temperature2m: Double? = null,
    @SerialName("apparent_temperature") val apparentTemperature: Double? = null,
    @SerialName("relative_humidity_2m") val relativeHumidity2m: Int? = null,
    @SerialName("is_day") val isDay: Int? = 1,
    @SerialName("precipitation") val precipitation: Double? = 0.0,
    @SerialName("weather_code") val weatherCode: Int? = 0,
    @SerialName("wind_speed_10m") val windSpeed10m: Double? = 0.0
)

@Serializable
data class HourlyWeatherDto(
    @SerialName("time") val time: List<String>? = emptyList(),
    @SerialName("temperature_2m") val temperature2m: List<Double?>? = emptyList(),
    @SerialName("apparent_temperature") val apparentTemperature: List<Double?>? = emptyList(),
    @SerialName("precipitation_probability") val precipitationProbability: List<Int?>? = emptyList(),
    @SerialName("weather_code") val weatherCode: List<Int?>? = emptyList(),
    @SerialName("is_day") val isDay: List<Int?>? = emptyList()
)

@Serializable
data class DailyWeatherDto(
    @SerialName("time") val time: List<String>? = emptyList(),
    @SerialName("weather_code") val weatherCode: List<Int?>? = emptyList(),
    @SerialName("temperature_2m_max") val temperature2mMax: List<Double?>? = emptyList(),
    @SerialName("temperature_2m_min") val temperature2mMin: List<Double?>? = emptyList(),
    @SerialName("uv_index_max") val uvIndexMax: List<Double?>? = emptyList(),
    @SerialName("precipitation_sum") val precipitationSum: List<Double?>? = emptyList(),
    @SerialName("precipitation_probability_max") val precipitationProbabilityMax: List<Int?>? = emptyList(),
    @SerialName("wind_speed_10m_max") val windSpeed10mMax: List<Double?>? = emptyList(),
    @SerialName("sunrise") val sunrise: List<String?>? = emptyList(),
    @SerialName("sunset") val sunset: List<String?>? = emptyList()
)

@Serializable
data class AirQualityResponseDto(
    @SerialName("current") val current: CurrentAirQualityDto? = null
)

@Serializable
data class CurrentAirQualityDto(
    @SerialName("european_aqi") val europeanAqi: Int? = null,
    @SerialName("pm10") val pm10: Double? = null,
    @SerialName("pm2_5") val pm25: Double? = null,
    @SerialName("dust") val dust: Double? = null,
    @SerialName("uv_index") val uvIndex: Double? = null
)

@Serializable
data class GeocodingResponseDto(
    @SerialName("results") val results: List<GeocodingItemDto>? = emptyList()
)

@Serializable
data class GeocodingItemDto(
    @SerialName("id") val id: Long? = null,
    @SerialName("name") val name: String? = null,
    @SerialName("admin1") val admin1: String? = null,
    @SerialName("admin2") val admin2: String? = null,
    @SerialName("country") val country: String? = null,
    @SerialName("latitude") val latitude: Double? = null,
    @SerialName("longitude") val longitude: Double? = null
)
