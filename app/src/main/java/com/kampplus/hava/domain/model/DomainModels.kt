package com.kampplus.hava.domain.model

import java.util.Locale

/**
 * Saf Domain Modelleri (Android, Retrofit, Room veya Compose bağımlılığı içermez).
 */
data class CityLocation(
    val id: String,
    val name: String,
    val admin1: String,
    val country: String,
    val latitude: Double,
    val longitude: Double
) {
    val displayTitle: String
        get() = if (admin1.isNotBlank() && !admin1.equals(name, ignoreCase = true)) {
            "$name ($admin1)"
        } else {
            name
        }
}

/**
 * Şehir kimliğinin tek kaynağı. Favori eşleştirmesi yalnızca bu kimlik üzerinden (birebir) yapılır;
 * yakın koordinatlı farklı ilçeler (ör. Kadıköy / Üsküdar) birbirine karışmaz.
 * Format eski sürümlerle aynıdır, bu yüzden kayıtlı favoriler geçerliliğini korur.
 */
object CityIdFactory {
    private val trLocale = Locale.forLanguageTag("tr-TR")

    fun create(name: String, latitude: Double, longitude: Double): String {
        val slug = name.lowercase(trLocale)
            .replace('ı', 'i').replace('ğ', 'g').replace('ü', 'u')
            .replace('ş', 's').replace('ö', 'o').replace('ç', 'c')
            .replace(Regex("[^a-z0-9]"), "")
        return "loc-$slug-${"%.2f".format(Locale.US, latitude)}-${"%.2f".format(Locale.US, longitude)}"
    }
}

data class HourlyWeatherPoint(
    val isoTime: String,
    val temperatureC: Double,
    val feelsLikeC: Double,
    val precipitationProbability: Int,
    val weatherCode: Int,
    val isDay: Boolean = true
)

data class DailyWeatherPoint(
    val isoDate: String,
    val weatherCode: Int,
    val maxTempC: Double,
    val minTempC: Double,
    val uvIndexMax: Double,
    val precipitationSumMm: Double,
    val maxRainProbability: Int,
    val maxWindSpeedKmh: Double,
    val sunriseIso: String? = null,
    val sunsetIso: String? = null
)

data class AirQualityDomainModel(
    val europeanAqi: Int,
    val pm25: Double,
    val pm10: Double,
    val dust: Double,
    val currentUvIndex: Double
)

data class WeatherDomainSnapshot(
    val city: CityLocation,
    val timezoneId: String,
    val localTimeFormatted: String,
    val currentTempC: Double,
    val feelsLikeC: Double,
    val humidityPercent: Int,
    val windSpeedKmh: Double,
    val currentPrecipitationMm: Double,
    val weatherCode: Int,
    val isDaylight: Boolean,
    val next48Hours: List<HourlyWeatherPoint>,
    val next7Days: List<DailyWeatherPoint>,
    val airQuality: AirQualityDomainModel,
    /** Verinin sunucudan alındığı an (epoch ms). */
    val fetchedAtEpochMs: Long = 0L,
    /** true ise ağ yokken yerel önbellekten gösterilen eski veridir. */
    val isOfflineData: Boolean = false
) {
    val isActivelyRainingOrSnowing: Boolean
        get() = currentPrecipitationMm > 0.05 || weatherCode >= 51

    val next12Hours: List<HourlyWeatherPoint>
        get() = next48Hours.take(12)

    val next24Hours: List<HourlyWeatherPoint>
        get() = next48Hours.take(24)

    val maxRainProbNext12h: Int
        get() = maxOf(
            if (isActivelyRainingOrSnowing) 85 else 0,
            next12Hours.maxOfOrNull { it.precipitationProbability } ?: 0
        )

    val maxRainProbNext48h: Int
        get() = maxOf(
            maxRainProbNext12h,
            next48Hours.maxOfOrNull { it.precipitationProbability } ?: 0
        )

    val effectiveUvIndex: Double
        get() {
            if (!isDaylight) return 0.0
            val dailyMax = next7Days.firstOrNull()?.uvIndexMax ?: airQuality.currentUvIndex
            val cloudFactor = if (weatherCode >= 61) 0.35 else 0.85
            return maxOf(airQuality.currentUvIndex, dailyMax * cloudFactor)
        }
}

enum class ActivityType {
    CAR_WASH,
    LAUNDRY,
    RUNNING,
    OUTDOOR_CAMPING
}

data class ActivityScoreDomainModel(
    val type: ActivityType,
    val title: String,
    val iconEmoji: String,
    val scoreOutOfTen: Int,
    val explanation: String
)

data class OutfitAdviceDomainModel(
    val headline: String,
    val criticalHourWarning: String,
    val topGarmentTitle: String,
    val topGarmentSubtitle: String,
    val umbrellaOrWindTitle: String,
    val umbrellaOrWindSubtitle: String,
    val sunAndSkinTitle: String,
    val sunAndSkinSubtitle: String
)

/** Favori şehir ve en son bilinen hava özeti. */
data class FavoriteCity(
    val city: CityLocation,
    val lastTempC: Double,
    val lastFeelsLikeC: Double,
    val lastWeatherCode: Int,
    val lastRainProbability: Int,
    val addedAtEpochMs: Long,
    val updatedAtEpochMs: Long
)
