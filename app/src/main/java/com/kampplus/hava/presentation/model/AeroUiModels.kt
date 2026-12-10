package com.kampplus.hava.presentation.model

import androidx.compose.runtime.Immutable
import com.kampplus.hava.domain.model.CityLocation

/**
 * Compose ekranlarının doğrudan çizdiği, değişmez (@Immutable) UI modelleri.
 * Metin etiketleri (ör. "Hissedilen") strings.xml'den gelir; burada yalnızca biçimlenmiş değerler tutulur.
 */
@Immutable
data class WeatherUiModel(
    val city: CityLocation,
    val regionSubtitle: String,
    val localTime: String,
    val isDay: Boolean,
    val temperature: String,
    val conditionLabel: String,
    val conditionEmoji: String,
    val feelsLike: String,
    val high: String,
    val low: String,
    val updatedAt: String,
    val isOffline: Boolean,
    val details: WeatherDetailsUiModel,
    val outfit: OutfitCardUiModel,
    val activityScores: List<ActivityScoreUiModel>,
    val hourly: List<HourlyItemUiModel>,
    val daily: List<DailyItemUiModel>,
    val shareText: String
)

enum class AqiLevel { GOOD, FAIR, MODERATE, POOR, VERY_POOR, EXTREME }

@Immutable
data class WeatherDetailsUiModel(
    val wind: String,
    val humidity: String,
    val uvIndex: String,
    val aqi: String,
    val aqiLevel: AqiLevel,
    val pm25: String,
    val rainChance: String,
    val sunrise: String?,
    val sunset: String?
)

@Immutable
data class OutfitCardUiModel(
    val headline: String,
    val criticalHourWarning: String,
    val topGarmentTitle: String,
    val topGarmentSubtitle: String,
    val umbrellaTitle: String,
    val umbrellaSubtitle: String,
    val sunTitle: String,
    val sunSubtitle: String
)

@Immutable
data class ActivityScoreUiModel(
    val id: String,
    val title: String,
    val iconEmoji: String,
    val score: Int,
    val progressFraction: Float,
    val explanation: String
)

@Immutable
data class HourlyItemUiModel(
    val id: String,
    val isNow: Boolean,
    val hourLabel: String,
    val emoji: String,
    val temperature: String,
    val rainProbability: Int
)

@Immutable
data class DailyItemUiModel(
    val id: String,
    /** 0 = bugün, 1 = yarın, diğerleri için [weekdayName] kullanılır. */
    val dayIndex: Int,
    val weekdayName: String,
    val emoji: String,
    val high: String,
    val low: String,
    val rainProbability: Int,
    /** Haftalık sıcaklık aralığı içindeki konum (0..1); aralık çubuğu çizimi için. */
    val rangeStart: Float,
    val rangeEnd: Float
)

enum class TemperatureComparison { CURRENT_CITY, WARMER, COLDER, SAME, UNKNOWN }

@Immutable
data class FavoriteItemUiModel(
    val city: CityLocation,
    val title: String,
    val subtitle: String,
    val temperature: String,
    val emoji: String,
    val conditionLabel: String,
    val comparison: TemperatureComparison,
    val baseCityName: String,
    val deltaLabel: String,
    val updatedAt: String?
)
