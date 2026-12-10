package com.kampplus.hava.domain.scorer

import com.kampplus.hava.core.config.AeroThresholdsConfig
import com.kampplus.hava.domain.model.ActivityScoreDomainModel
import com.kampplus.hava.domain.model.ActivityType
import com.kampplus.hava.domain.model.WeatherDomainSnapshot
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * Open/Closed Principle (OCP) — Strategy Pattern:
 * Yeni bir aktivite skoru (ör. Bisiklet, Balıkçılık, Fotoğrafçılık) eklemek için
 * mevcut hiçbir sınıfı değiştirmeye gerek yoktur; yalnızca bu arayüzü implemente eden
 * yeni bir sınıf yazılıp Hilt @IntoSet ile bağlanır.
 */
interface ActivityScorer {
    val type: ActivityType
    val displayOrder: Int
    fun evaluate(snapshot: WeatherDomainSnapshot): ActivityScoreDomainModel
}

class CarWashActivityScorer @Inject constructor() : ActivityScorer {
    override val type: ActivityType = ActivityType.CAR_WASH
    override val displayOrder: Int = 1

    override fun evaluate(snapshot: WeatherDomainSnapshot): ActivityScoreDomainModel {
        var penalty = 0
        val maxRain48h = snapshot.maxRainProbNext48h
        val sumRain48h = snapshot.next7Days.take(2).sumOf { it.precipitationSumMm }
        val hasRainCodeIn48h = snapshot.next48Hours.any { it.weatherCode >= AeroThresholdsConfig.WMO_MIN_PRECIPITATION_CODE }

        if (snapshot.isActivelyRainingOrSnowing || maxRain48h >= AeroThresholdsConfig.RAIN_PROB_SEVERE_PERCENT || sumRain48h >= 3.0) {
            penalty += 8
        } else if (maxRain48h >= AeroThresholdsConfig.RAIN_PROB_SIGNIFICANT_PERCENT || sumRain48h >= 1.0 || hasRainCodeIn48h) {
            penalty += 5
        } else if (maxRain48h >= AeroThresholdsConfig.RAIN_PROB_LOW_PERCENT) {
            penalty += 2
        }

        if (snapshot.airQuality.dust > AeroThresholdsConfig.DUST_SIGNIFICANT_UG_M3) penalty += 3
        if (snapshot.currentTempC <= AeroThresholdsConfig.FREEZING_TEMP_C) penalty += 4

        val score = (AeroThresholdsConfig.SCORE_MAX - penalty).coerceIn(
            AeroThresholdsConfig.SCORE_MIN,
            AeroThresholdsConfig.SCORE_MAX
        )

        val reason = when {
            score <= 3 -> "48 saat içinde %$maxRain48h yağış veya toz taşınımı var; yıkarsan çamur lekesi kalabilir."
            score <= 6 -> "48 saatlik pencerede %$maxRain48h yerel yağış ihtimali var; kapalı otoparkın varsa yıka."
            else -> "Önümüzdeki 48 saat yağış ve toz görünmüyor; aracın uzun süre tertemiz kalır."
        }

        return ActivityScoreDomainModel(
            type = type,
            title = "Araba Yıkama",
            iconEmoji = "🚗",
            scoreOutOfTen = score,
            explanation = reason
        )
    }
}

class LaundryActivityScorer @Inject constructor() : ActivityScorer {
    override val type: ActivityType = ActivityType.LAUNDRY
    override val displayOrder: Int = 2

    override fun evaluate(snapshot: WeatherDomainSnapshot): ActivityScoreDomainModel {
        var penalty = 0
        val maxRain12h = snapshot.maxRainProbNext12h

        if (snapshot.isActivelyRainingOrSnowing || maxRain12h >= AeroThresholdsConfig.RAIN_PROB_HIGH_PERCENT) {
            penalty += 9
        } else if (maxRain12h >= AeroThresholdsConfig.RAIN_PROB_MEDIUM_PERCENT) {
            penalty += 5
        }

        if (snapshot.currentTempC <= AeroThresholdsConfig.LAUNDRY_COLD_LIMIT_C) penalty += 5
        else if (snapshot.currentTempC < 10.0) penalty += 3

        if (snapshot.humidityPercent >= AeroThresholdsConfig.HUMIDITY_HIGH_PERCENT) penalty += 4
        else if (snapshot.humidityPercent >= AeroThresholdsConfig.HUMIDITY_MODERATE_PERCENT) penalty += 2

        if (snapshot.airQuality.dust > 40.0 || snapshot.airQuality.europeanAqi > AeroThresholdsConfig.AQI_SENSITIVE_LIMIT) {
            penalty += 3
        }

        val score = (AeroThresholdsConfig.SCORE_MAX - penalty).coerceIn(
            AeroThresholdsConfig.SCORE_MIN,
            AeroThresholdsConfig.SCORE_MAX
        )

        val reason = when {
            snapshot.isActivelyRainingOrSnowing || maxRain12h >= 50 ->
                "12 saat içinde %$maxRain12h yağış riski var; çamaşırları iç mekanda kurut."
            snapshot.currentTempC <= 4.0 ->
                "Hava çok soğuk (${snapshot.currentTempC.roundToInt()}°C); dışarıda kuruma çok yavaş olur."
            snapshot.humidityPercent >= 78 ->
                "Nem %${snapshot.humidityPercent} ile yüksek; kalın kumaşların kuruması uzayabilir."
            else ->
                "Nem (%${snapshot.humidityPercent}) ve rüzgar çamaşırların hızlı kuruması için ideal."
        }

        return ActivityScoreDomainModel(
            type = type,
            title = "Çamaşır Kurutma",
            iconEmoji = "🧺",
            scoreOutOfTen = score,
            explanation = reason
        )
    }
}

class RunningActivityScorer @Inject constructor() : ActivityScorer {
    override val type: ActivityType = ActivityType.RUNNING
    override val displayOrder: Int = 3

    override fun evaluate(snapshot: WeatherDomainSnapshot): ActivityScoreDomainModel {
        var penalty = 0
        val maxRain12h = snapshot.maxRainProbNext12h
        val aqi = snapshot.airQuality.europeanAqi

        if (snapshot.isActivelyRainingOrSnowing || maxRain12h >= 65) penalty += 7
        else if (maxRain12h >= 40) penalty += 3

        if (aqi > AeroThresholdsConfig.AQI_UNHEALTHY_LIMIT) penalty += 6
        else if (aqi > AeroThresholdsConfig.AQI_MODERATE_LIMIT) penalty += 3

        if (snapshot.feelsLikeC < AeroThresholdsConfig.FREEZING_TEMP_C || snapshot.feelsLikeC > AeroThresholdsConfig.EXTREME_HEAT_LIMIT_C) {
            penalty += 5
        } else if (snapshot.feelsLikeC < AeroThresholdsConfig.COLD_COAT_LIMIT_C || snapshot.feelsLikeC > 28.0) {
            penalty += 2
        }

        if (snapshot.windSpeedKmh > AeroThresholdsConfig.WIND_GALE_KMH) penalty += 4

        val score = (AeroThresholdsConfig.SCORE_MAX - penalty).coerceIn(
            AeroThresholdsConfig.SCORE_MIN,
            AeroThresholdsConfig.SCORE_MAX
        )

        val reason = when {
            aqi > 75 -> "Hava kalitesi (AQI $aqi) hassas düzeyde; açık havada yüksek nabızlı koşudan kaçın."
            score <= 4 -> "Yağış (%$maxRain12h) veya sert rüzgar nedeniyle kapalı salon antrenmanı daha güvenli."
            else -> "Temiz hava (AQI $aqi) ve sıcaklık yürüyüş/koşu için oldukça elverişli."
        }

        return ActivityScoreDomainModel(
            type = type,
            title = "Koşu & Yürüyüş",
            iconEmoji = "🏃",
            scoreOutOfTen = score,
            explanation = reason
        )
    }
}

class OutdoorActivityScorer @Inject constructor() : ActivityScorer {
    override val type: ActivityType = ActivityType.OUTDOOR_CAMPING
    override val displayOrder: Int = 4

    override fun evaluate(snapshot: WeatherDomainSnapshot): ActivityScoreDomainModel {
        var penalty = 0
        val maxRain12h = snapshot.maxRainProbNext12h

        if (snapshot.isActivelyRainingOrSnowing || maxRain12h >= 55) penalty += 7
        else if (maxRain12h >= 30) penalty += 3

        if (snapshot.feelsLikeC < 8.0 || snapshot.feelsLikeC > 34.0) penalty += 5
        else if (snapshot.feelsLikeC < 14.0 || snapshot.feelsLikeC > 29.0) penalty += 2

        if (snapshot.windSpeedKmh > AeroThresholdsConfig.WIND_STRONG_KMH) penalty += 3
        if (snapshot.effectiveUvIndex >= AeroThresholdsConfig.UV_VERY_HIGH_THRESHOLD) penalty += 2

        val score = (AeroThresholdsConfig.SCORE_MAX - penalty).coerceIn(
            AeroThresholdsConfig.SCORE_MIN,
            AeroThresholdsConfig.SCORE_MAX
        )

        val reason = when {
            score <= 4 -> "Yağış, soğuk veya sert rüzgar nedeniyle kapalı mekanlar daha konforlu."
            score <= 7 -> "Rüzgar koridoru olmayan korunaklı dış mekanları tercih etmen önerilir."
            else -> "Sahil yürüyüşü, açık hava kahvesi ve kamp için çok keyifli bir atmosfer."
        }

        return ActivityScoreDomainModel(
            type = type,
            title = "Açık Hava & Sahil",
            iconEmoji = "⛺",
            scoreOutOfTen = score,
            explanation = reason
        )
    }
}
