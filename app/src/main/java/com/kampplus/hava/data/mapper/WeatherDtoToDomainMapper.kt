package com.kampplus.hava.data.mapper

import com.kampplus.hava.core.config.AeroThresholdsConfig
import com.kampplus.hava.data.remote.dto.AirQualityResponseDto
import com.kampplus.hava.data.remote.dto.ForecastResponseDto
import com.kampplus.hava.data.remote.dto.GeocodingItemDto
import com.kampplus.hava.domain.model.AirQualityDomainModel
import com.kampplus.hava.domain.model.CityIdFactory
import com.kampplus.hava.domain.model.CityLocation
import com.kampplus.hava.domain.model.DailyWeatherPoint
import com.kampplus.hava.domain.model.HourlyWeatherPoint
import com.kampplus.hava.domain.model.WeatherDomainSnapshot
import javax.inject.Inject

/**
 * Saatlik tahmin penceresini şehrin yerel saatine hizalar (cihazın saat dilimine değil).
 */
class ForecastTimeWindowSlicer @Inject constructor() {
    fun findStartIndexForCityLocalTime(currentIsoTime: String?, hourlyTimes: List<String>): Int {
        if (hourlyTimes.isEmpty() || currentIsoTime.isNullOrBlank()) return 0
        val hourPrefix = currentIsoTime.take(13) // "YYYY-MM-DDTHH"
        val index = hourlyTimes.indexOfFirst { it.take(13) >= hourPrefix }
        return if (index >= 0) index else hourlyTimes.size
    }
}

/**
 * Yalnızca ağ DTO'larını temiz ve sınırlandırılmış (clamped) Domain modellerine dönüştürür.
 */
class WeatherDtoToDomainMapper @Inject constructor(
    private val timeWindowSlicer: ForecastTimeWindowSlicer
) {

    /**
     * @param nowLocalIsoOverride Çevrimdışı önbellekten gösterimde saatlik pencerenin "şimdi"den
     * başlaması için şehrin yerel saatindeki güncel zaman ("YYYY-MM-DDTHH:mm").
     */
    fun mapToDomainSnapshot(
        city: CityLocation,
        forecastDto: ForecastResponseDto,
        airDto: AirQualityResponseDto?,
        fetchedAtEpochMs: Long = 0L,
        isOfflineData: Boolean = false,
        nowLocalIsoOverride: String? = null
    ): WeatherDomainSnapshot {
        val current = forecastDto.current
        val tempC = (current?.temperature2m ?: 18.0).coerceIn(
            AeroThresholdsConfig.TEMP_MIN_CLAMP_C,
            AeroThresholdsConfig.TEMP_MAX_CLAMP_C
        )
        val feelsC = (current?.apparentTemperature ?: tempC).coerceIn(
            AeroThresholdsConfig.FEELS_LIKE_MIN_CLAMP_C,
            AeroThresholdsConfig.FEELS_LIKE_MAX_CLAMP_C
        )
        val humidity = (current?.relativeHumidity2m ?: 60).coerceIn(0, 100)
        val windKmh = (current?.windSpeed10m ?: 0.0).coerceIn(0.0, 250.0)
        val precipMm = (current?.precipitation ?: 0.0).coerceAtLeast(0.0)
        val code = current?.weatherCode ?: 0
        val isDay = (current?.isDay ?: 1) == 1

        val rawHourly = forecastDto.hourly
        val times = rawHourly?.time.orEmpty()
        val startIdx = timeWindowSlicer.findStartIndexForCityLocalTime(
            nowLocalIsoOverride ?: current?.time,
            times
        )

        val hourlyList = (startIdx until minOf(times.size, startIdx + AeroThresholdsConfig.WINDOW_HOURS_48)).map { idx ->
            val hTemp = (rawHourly?.temperature2m?.getOrNull(idx) ?: tempC).coerceIn(
                AeroThresholdsConfig.TEMP_MIN_CLAMP_C,
                AeroThresholdsConfig.TEMP_MAX_CLAMP_C
            )
            val hFeels = (rawHourly?.apparentTemperature?.getOrNull(idx) ?: hTemp).coerceIn(
                AeroThresholdsConfig.FEELS_LIKE_MIN_CLAMP_C,
                AeroThresholdsConfig.FEELS_LIKE_MAX_CLAMP_C
            )
            HourlyWeatherPoint(
                isoTime = times[idx],
                temperatureC = hTemp,
                feelsLikeC = hFeels,
                precipitationProbability = (rawHourly?.precipitationProbability?.getOrNull(idx) ?: 0).coerceIn(0, 100),
                weatherCode = rawHourly?.weatherCode?.getOrNull(idx) ?: code,
                isDay = (rawHourly?.isDay?.getOrNull(idx) ?: 1) == 1
            )
        }

        val rawDaily = forecastDto.daily
        val dailyTimes = rawDaily?.time.orEmpty()
        val dailyList = dailyTimes.indices.take(AeroThresholdsConfig.WINDOW_DAYS_7).map { dIdx ->
            val maxT = (rawDaily?.temperature2mMax?.getOrNull(dIdx) ?: tempC).coerceIn(
                AeroThresholdsConfig.TEMP_MIN_CLAMP_C,
                AeroThresholdsConfig.TEMP_MAX_CLAMP_C
            )
            val minT = (rawDaily?.temperature2mMin?.getOrNull(dIdx) ?: tempC).coerceIn(
                AeroThresholdsConfig.TEMP_MIN_CLAMP_C,
                maxT
            )
            DailyWeatherPoint(
                isoDate = dailyTimes[dIdx],
                weatherCode = rawDaily?.weatherCode?.getOrNull(dIdx) ?: code,
                maxTempC = maxT,
                minTempC = minT,
                uvIndexMax = (rawDaily?.uvIndexMax?.getOrNull(dIdx) ?: 3.5).coerceIn(0.0, 16.0),
                precipitationSumMm = (rawDaily?.precipitationSum?.getOrNull(dIdx) ?: 0.0).coerceAtLeast(0.0),
                maxRainProbability = (rawDaily?.precipitationProbabilityMax?.getOrNull(dIdx) ?: 0).coerceIn(0, 100),
                maxWindSpeedKmh = (rawDaily?.windSpeed10mMax?.getOrNull(dIdx) ?: windKmh).coerceIn(0.0, 250.0),
                sunriseIso = rawDaily?.sunrise?.getOrNull(dIdx),
                sunsetIso = rawDaily?.sunset?.getOrNull(dIdx)
            )
        }

        val airCurrent = airDto?.current
        val airDomain = AirQualityDomainModel(
            europeanAqi = (airCurrent?.europeanAqi ?: 25).coerceIn(0, 500),
            pm25 = (airCurrent?.pm25 ?: 8.0).coerceIn(0.0, 999.0),
            pm10 = (airCurrent?.pm10 ?: 16.0).coerceIn(0.0, 999.0),
            dust = (airCurrent?.dust ?: 2.0).coerceIn(0.0, 1000.0),
            currentUvIndex = (airCurrent?.uvIndex ?: if (isDay) 3.0 else 0.0).coerceIn(0.0, 16.0)
        )

        val localHourStr = current?.time?.takeIf { it.length >= 16 }?.substring(11, 16) ?: "12:00"

        return WeatherDomainSnapshot(
            city = city,
            timezoneId = forecastDto.timezone ?: "Europe/Istanbul",
            localTimeFormatted = localHourStr,
            currentTempC = tempC,
            feelsLikeC = feelsC,
            humidityPercent = humidity,
            windSpeedKmh = windKmh,
            currentPrecipitationMm = precipMm,
            weatherCode = code,
            isDaylight = isDay,
            next48Hours = hourlyList,
            next7Days = dailyList,
            airQuality = airDomain,
            fetchedAtEpochMs = fetchedAtEpochMs,
            isOfflineData = isOfflineData
        )
    }

    fun mapGeocodingDtoToDomain(dto: GeocodingItemDto): CityLocation? {
        val name = dto.name?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val lat = dto.latitude ?: return null
        val lon = dto.longitude ?: return null
        return CityLocation(
            id = CityIdFactory.create(name, lat, lon),
            name = name,
            admin1 = dto.admin1?.trim().orEmpty(),
            country = dto.country?.trim().orEmpty(),
            latitude = lat,
            longitude = lon
        )
    }
}
