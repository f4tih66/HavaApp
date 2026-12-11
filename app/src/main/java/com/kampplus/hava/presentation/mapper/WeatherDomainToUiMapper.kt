package com.kampplus.hava.presentation.mapper

import com.kampplus.hava.core.time.Clock
import com.kampplus.hava.domain.model.CityLocation
import com.kampplus.hava.domain.model.FavoriteCity
import com.kampplus.hava.domain.usecase.CityDashboardDomainBundle
import com.kampplus.hava.presentation.model.ActivityScoreUiModel
import com.kampplus.hava.presentation.model.AqiLevel
import com.kampplus.hava.presentation.model.DailyItemUiModel
import com.kampplus.hava.presentation.model.FavoriteItemUiModel
import com.kampplus.hava.presentation.model.HourlyItemUiModel
import com.kampplus.hava.presentation.model.OutfitCardUiModel
import com.kampplus.hava.presentation.model.TemperatureComparison
import com.kampplus.hava.presentation.model.WeatherDetailsUiModel
import com.kampplus.hava.presentation.model.WeatherUiModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Domain modellerini Compose ekranlarının çizeceği UI modellerine dönüştürür.
 */
class WeatherDomainToUiMapper @Inject constructor(
    private val clock: Clock
) {
    private val trLocale = Locale.forLanguageTag("tr-TR")
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", trLocale)
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("d MMM HH:mm", trLocale)

    fun formatTemperature(celsius: Double, useFahrenheit: Boolean, includeUnit: Boolean = false): String {
        val value = if (useFahrenheit) (celsius * 9.0 / 5.0 + 32.0).roundToInt() else celsius.roundToInt()
        val unit = if (!includeUnit) "°" else if (useFahrenheit) "°F" else "°C"
        return "$value$unit"
    }

    fun formatDelta(celsiusDiff: Double, useFahrenheit: Boolean): String {
        val scaled = if (useFahrenheit) (abs(celsiusDiff) * 9.0 / 5.0).roundToInt() else abs(celsiusDiff).roundToInt()
        return "$scaled°"
    }

    /** Cihazın saat diliminde "14:05" (bugünse) veya "3 Ara 14:05" biçimi. */
    fun formatUpdatedAt(epochMs: Long): String {
        val zone = ZoneId.systemDefault()
        val time = Instant.ofEpochMilli(epochMs).atZone(zone)
        val today = Instant.ofEpochMilli(clock.nowMs()).atZone(zone).toLocalDate()
        return if (time.toLocalDate() == today) time.format(timeFormatter) else time.format(dateTimeFormatter)
    }

    fun mapBundleToUiModel(bundle: CityDashboardDomainBundle, useFahrenheit: Boolean): WeatherUiModel {
        val s = bundle.snapshot
        val today = s.next7Days.firstOrNull()
        val condition = classifyWmoCode(s.weatherCode, s.isDaylight)
        val temperature = formatTemperature(s.currentTempC, useFahrenheit)
        val feelsLike = formatTemperature(s.feelsLikeC, useFahrenheit)
        val high = formatTemperature(today?.maxTempC ?: s.currentTempC, useFahrenheit)
        val low = formatTemperature(today?.minTempC ?: s.currentTempC, useFahrenheit)

        val weekMin = s.next7Days.minOfOrNull { it.minTempC } ?: 0.0
        val weekMax = s.next7Days.maxOfOrNull { it.maxTempC } ?: 0.0
        val span = (weekMax - weekMin).takeIf { it > 0.0 } ?: 1.0

        return WeatherUiModel(
            city = s.city,
            regionSubtitle = listOf(s.city.admin1, s.city.country)
                .filter { it.isNotBlank() && !it.equals(s.city.name, ignoreCase = true) }
                .distinct()
                .joinToString(" · "),
            localTime = s.localTimeFormatted,
            isDay = s.isDaylight,
            temperature = temperature,
            conditionLabel = condition.label,
            conditionEmoji = condition.emoji,
            feelsLike = feelsLike,
            high = high,
            low = low,
            updatedAt = formatUpdatedAt(s.fetchedAtEpochMs.takeIf { it > 0 } ?: clock.nowMs()),
            isOffline = s.isOfflineData,
            details = WeatherDetailsUiModel(
                wind = "${s.windSpeedKmh.roundToInt()} km/sa",
                humidity = "%${s.humidityPercent}",
                uvIndex = "%.1f".format(Locale.US, s.effectiveUvIndex),
                aqi = s.airQuality.europeanAqi.toString(),
                aqiLevel = aqiLevel(s.airQuality.europeanAqi),
                pm25 = "${"%.1f".format(Locale.US, s.airQuality.pm25)} µg/m³",
                rainChance = "%${s.maxRainProbNext12h}",
                sunrise = today?.sunriseIso?.let(::timeOf),
                sunset = today?.sunsetIso?.let(::timeOf)
            ),
            outfit = OutfitCardUiModel(
                headline = bundle.outfitAdvice.headline,
                criticalHourWarning = bundle.outfitAdvice.criticalHourWarning.removePrefix("⏰ "),
                topGarmentTitle = bundle.outfitAdvice.topGarmentTitle,
                topGarmentSubtitle = bundle.outfitAdvice.topGarmentSubtitle,
                umbrellaTitle = bundle.outfitAdvice.umbrellaOrWindTitle,
                umbrellaSubtitle = bundle.outfitAdvice.umbrellaOrWindSubtitle,
                sunTitle = bundle.outfitAdvice.sunAndSkinTitle,
                sunSubtitle = bundle.outfitAdvice.sunAndSkinSubtitle
            ),
            activityScores = bundle.activityScores.map { score ->
                ActivityScoreUiModel(
                    id = score.type.name,
                    title = score.title,
                    iconEmoji = score.iconEmoji,
                    score = score.scoreOutOfTen,
                    progressFraction = (score.scoreOutOfTen / 10f).coerceIn(0f, 1f),
                    explanation = score.explanation
                )
            },
            hourly = s.next24Hours.mapIndexed { index, hour ->
                HourlyItemUiModel(
                    id = hour.isoTime,
                    isNow = index == 0,
                    hourLabel = timeOf(hour.isoTime) ?: hour.isoTime,
                    emoji = classifyWmoCode(hour.weatherCode, hour.isDay).emoji,
                    temperature = formatTemperature(hour.temperatureC, useFahrenheit),
                    rainProbability = hour.precipitationProbability
                )
            },
            daily = s.next7Days.mapIndexed { idx, day ->
                DailyItemUiModel(
                    id = day.isoDate,
                    dayIndex = idx,
                    weekdayName = weekdayOf(day.isoDate),
                    emoji = classifyWmoCode(day.weatherCode, isDay = true).emoji,
                    high = formatTemperature(day.maxTempC, useFahrenheit),
                    low = formatTemperature(day.minTempC, useFahrenheit),
                    rainProbability = day.maxRainProbability,
                    rangeStart = ((day.minTempC - weekMin) / span).toFloat().coerceIn(0f, 1f),
                    rangeEnd = ((day.maxTempC - weekMin) / span).toFloat().coerceIn(0f, 1f)
                )
            },
            shareText = buildShareText(s.city, temperature, condition, feelsLike, high, low, bundle.outfitAdvice.umbrellaOrWindTitle)
        )
    }

    fun mapFavoriteToUi(
        favorite: FavoriteCity,
        baseCity: CityLocation?,
        baseTempC: Double?,
        useFahrenheit: Boolean
    ): FavoriteItemUiModel {
        val condition = classifyWmoCode(favorite.lastWeatherCode, isDay = true)
        val isCurrent = baseCity?.id == favorite.city.id
        val delta = baseTempC?.let { favorite.lastTempC - it }
        val comparison = when {
            isCurrent -> TemperatureComparison.CURRENT_CITY
            baseCity == null || delta == null -> TemperatureComparison.UNKNOWN
            delta.roundToInt() == 0 -> TemperatureComparison.SAME
            delta > 0 -> TemperatureComparison.WARMER
            else -> TemperatureComparison.COLDER
        }
        return FavoriteItemUiModel(
            city = favorite.city,
            title = favorite.city.name,
            subtitle = listOf(favorite.city.admin1, favorite.city.country)
                .filter { it.isNotBlank() && !it.equals(favorite.city.name, ignoreCase = true) }
                .distinct()
                .joinToString(" · "),
            temperature = formatTemperature(favorite.lastTempC, useFahrenheit),
            emoji = condition.emoji,
            conditionLabel = condition.label,
            comparison = comparison,
            baseCityName = baseCity?.name.orEmpty(),
            deltaLabel = delta?.let { formatDelta(it, useFahrenheit) }.orEmpty(),
            updatedAt = favorite.updatedAtEpochMs.takeIf { it > 0 }?.let(::formatUpdatedAt)
        )
    }

    private fun buildShareText(
        city: CityLocation,
        temperature: String,
        condition: WeatherCondition,
        feelsLike: String,
        high: String,
        low: String,
        umbrellaAdvice: String
    ): String = buildString {
        append("${condition.emoji} ${city.displayTitle}: $temperature, ${condition.label}\n")
        append("Hissedilen $feelsLike · En yüksek $high / En düşük $low\n")
        append("Tavsiye: $umbrellaAdvice\n")
        append("— Hava Asistanım ile paylaşıldı")
    }

    private fun timeOf(iso: String): String? = iso.takeIf { it.length >= 16 }?.substring(11, 16)

    private fun weekdayOf(isoDate: String): String = runCatching {
        LocalDate.parse(isoDate).dayOfWeek.getDisplayName(TextStyle.FULL, trLocale)
            .replaceFirstChar { it.titlecase(trLocale) }
    }.getOrDefault(isoDate)

    private fun aqiLevel(aqi: Int): AqiLevel = when {
        aqi <= 20 -> AqiLevel.GOOD
        aqi <= 40 -> AqiLevel.FAIR
        aqi <= 60 -> AqiLevel.MODERATE
        aqi <= 80 -> AqiLevel.POOR
        aqi <= 100 -> AqiLevel.VERY_POOR
        else -> AqiLevel.EXTREME
    }

    data class WeatherCondition(val label: String, val emoji: String)

    /** WMO hava durumu kodlarını Türkçe etiket ve emojiye çevirir. */
    fun classifyWmoCode(code: Int, isDay: Boolean): WeatherCondition = when (code) {
        0 -> if (isDay) WeatherCondition("Açık ve güneşli", "☀️") else WeatherCondition("Açık", "🌙")
        1 -> if (isDay) WeatherCondition("Çoğunlukla açık", "🌤️") else WeatherCondition("Az bulutlu", "🌙")
        2 -> WeatherCondition("Parçalı bulutlu", if (isDay) "⛅" else "☁️")
        3 -> WeatherCondition("Kapalı", "☁️")
        45, 48 -> WeatherCondition("Sisli", "🌫️")
        51, 53, 55 -> WeatherCondition("Çisenti", "🌦️")
        56, 57 -> WeatherCondition("Donan çisenti", "🌧️")
        61, 63 -> WeatherCondition("Yağmurlu", "🌧️")
        65 -> WeatherCondition("Kuvvetli yağmur", "🌧️")
        66, 67 -> WeatherCondition("Donan yağmur", "🌧️")
        71, 73 -> WeatherCondition("Kar yağışlı", "🌨️")
        75 -> WeatherCondition("Yoğun kar", "❄️")
        77 -> WeatherCondition("Kar taneleri", "🌨️")
        80, 81 -> WeatherCondition("Sağanak yağış", "🌦️")
        82 -> WeatherCondition("Şiddetli sağanak", "⛈️")
        85, 86 -> WeatherCondition("Kar sağanağı", "🌨️")
        95 -> WeatherCondition("Gök gürültülü fırtına", "⛈️")
        96, 99 -> WeatherCondition("Dolu ve fırtına", "⛈️")
        else -> WeatherCondition("Bulutlu", "☁️")
    }
}
