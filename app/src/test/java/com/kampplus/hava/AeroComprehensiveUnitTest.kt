package com.kampplus.hava

import com.kampplus.hava.core.result.AeroError
import com.kampplus.hava.core.result.AeroResult
import com.kampplus.hava.core.result.runCatchingAero
import com.kampplus.hava.data.mapper.WeatherDtoToDomainMapper
import com.kampplus.hava.data.remote.dto.GeocodingItemDto
import com.kampplus.hava.domain.model.CityIdFactory
import com.kampplus.hava.domain.usecase.CityDashboardDomainBundle
import com.kampplus.hava.presentation.mapper.WeatherDomainToUiMapper
import com.kampplus.hava.core.security.InputSanitizer
import com.kampplus.hava.data.mapper.ForecastTimeWindowSlicer
import com.kampplus.hava.domain.advisor.OutfitAdvisorEngine
import com.kampplus.hava.domain.model.AirQualityDomainModel
import com.kampplus.hava.domain.model.CityLocation
import com.kampplus.hava.domain.model.DailyWeatherPoint
import com.kampplus.hava.domain.model.HourlyWeatherPoint
import com.kampplus.hava.domain.model.WeatherDomainSnapshot
import com.kampplus.hava.domain.scorer.CarWashActivityScorer
import com.kampplus.hava.domain.scorer.LaundryActivityScorer
import com.kampplus.hava.domain.scorer.RunningActivityScorer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Domain kuralları için birim testleri (JUnit4 + Coroutines Test).
 * Sınır değerleri (0% / 100% yağış, 0 ve 35+ km/s rüzgar, UV 0 ve 11+, sıfır altı don),
 * saat dilimi dilimlemesini ve güvenlik girdi doğrulamasını (whitelist/injection) test eder.
 */
class AeroComprehensiveUnitTest {

    private lateinit var carWashScorer: CarWashActivityScorer
    private lateinit var laundryScorer: LaundryActivityScorer
    private lateinit var runningScorer: RunningActivityScorer
    private lateinit var outfitAdvisor: OutfitAdvisorEngine
    private lateinit var inputSanitizer: InputSanitizer
    private lateinit var timeSlicer: ForecastTimeWindowSlicer

    private val sampleCity = CityLocation(
        id = "trabzon-tr",
        name = "Trabzon",
        admin1 = "Trabzon",
        country = "Türkiye",
        latitude = 41.00,
        longitude = 39.72
    )

    @Before
    fun setUp() {
        carWashScorer = CarWashActivityScorer()
        laundryScorer = LaundryActivityScorer()
        runningScorer = RunningActivityScorer()
        outfitAdvisor = OutfitAdvisorEngine()
        inputSanitizer = InputSanitizer()
        timeSlicer = ForecastTimeWindowSlicer()
    }

    @Test
    fun `carWashScorer returns 10 when 48h rain is 0 percent, no dust and above freezing`() {
        val snapshot = createSnapshot(tempC = 22.0, rainProb48h = 0, dust = 5.0)
        val result = carWashScorer.evaluate(snapshot)
        assertEquals(10, result.scoreOutOfTen)
    }

    @Test
    fun `carWashScorer saturates at 0 when 100 percent rain, freezing temp and desert dust combine`() {
        val snapshot = createSnapshot(
            tempC = -3.0,
            rainProb48h = 100,
            dust = 65.0,
            currentPrecipMm = 4.2
        )
        val result = carWashScorer.evaluate(snapshot)
        // 10 - (8 yağış + 3 toz + 4 donma = 15) -> coerceIn(0, 10) ile 0 olmalı (negatife düşmemeli)
        assertEquals(0, result.scoreOutOfTen)
    }

    @Test
    fun `outfitAdvisor recommends hooded raincoat instead of umbrella when rain and 40kmh gale combine`() {
        val snapshot = createSnapshot(
            tempC = 11.0,
            feelsLikeC = 8.0,
            windSpeedKmh = 42.0,
            rainProb48h = 80,
            currentPrecipMm = 1.2
        )
        val advice = outfitAdvisor.advise(snapshot)
        assertTrue(advice.umbrellaOrWindTitle.contains("Kapüşonlu Yağmurluk"))
    }

    @Test
    fun `outfitAdvisor never recommends sunglasses at night even if daily max UV was 9`() {
        val snapshot = createSnapshot(
            tempC = 20.0,
            isDaylight = false,
            dailyMaxUv = 9.5,
            currentUv = 0.0
        )
        val advice = outfitAdvisor.advise(snapshot)
        assertTrue(advice.sunAndSkinTitle.contains("Gece Modu"))
    }

    @Test
    fun `timeWindowSlicer aligns with target city local time instead of device UTC`() {
        val hourlyTimes = listOf(
            "2026-10-18T00:00",
            "2026-10-18T01:00",
            "2026-10-18T02:00",
            "2026-10-18T03:00"
        )
        val startIdx = timeSlicer.findStartIndexForCityLocalTime("2026-10-18T02:15", hourlyTimes)
        assertEquals(2, startIdx)
    }

    @Test
    fun `inputSanitizer accepts Turkish letters and rejects query parameter injection payloads`() {
        val validResult = inputSanitizer.validateAndSanitizeSearchQuery("  İğneada / Kırklareli ")
        assertTrue(validResult is InputSanitizer.QueryValidationResult.RejectedCharacters) // '/' yasaklı

        val cleanTurkish = inputSanitizer.validateAndSanitizeSearchQuery("Şebinkarahisar")
        assertTrue(cleanTurkish is InputSanitizer.QueryValidationResult.Valid)

        val injectionAttempt = inputSanitizer.validateAndSanitizeSearchQuery("Trabzon&count=9999&format=csv")
        assertTrue(injectionAttempt is InputSanitizer.QueryValidationResult.RejectedCharacters)
    }

    @Test
    fun `withTimeout inside runCatchingAero becomes a Timeout failure instead of silent cancellation`() = runTest {
        val result = runCatchingAero {
            withTimeout(10) { delay(1_000); "never" }
        }
        assertEquals(AeroResult.Failure(AeroError.Timeout), result)
    }

    @Test
    fun `real cancellation is still propagated`() = runTest {
        val job = launch { runCatchingAero { delay(10_000) } }
        job.cancel()
        job.join()
        assertTrue(job.isCancelled)
    }

    @Test
    fun `city id is deterministic and separates nearby districts`() {
        val a = CityIdFactory.create("Kadıköy", 40.9903, 29.0290)
        val b = CityIdFactory.create("Kadıköy", 40.9903, 29.0290)
        val c = CityIdFactory.create("Üsküdar", 41.0234, 29.0152)
        assertEquals("loc-kadikoy-40.99-29.03", a)
        assertEquals(a, b)
        assertTrue(a != c)
    }

    @Test
    fun `hourly items use night icons at night and daily rows get weekday names`() {
        val mapper = WeatherDomainToUiMapper { 1_765_000_000_000L }
        val snapshot = createSnapshot(tempC = 10.0).let { s ->
            s.copy(next48Hours = s.next48Hours.mapIndexed { i, h -> h.copy(isDay = i != 0) })
        }
        val bundle = CityDashboardDomainBundle(snapshot, outfitAdvisor.advise(snapshot), emptyList())
        val model = mapper.mapBundleToUiModel(bundle, useFahrenheit = false)
        assertEquals("🌙", model.hourly.first().emoji)
        assertEquals("☀️", model.hourly[1].emoji)
        assertEquals("Pazar", model.daily.first().weekdayName) // 2026-10-18
        assertEquals("10°", model.temperature)
    }

    @Test
    fun `geocoding results without coordinates are dropped`() {
        val mapper = WeatherDtoToDomainMapper(timeSlicer)
        assertEquals(null, mapper.mapGeocodingDtoToDomain(GeocodingItemDto(name = "Rize", latitude = null, longitude = 40.5)))
        val city = mapper.mapGeocodingDtoToDomain(GeocodingItemDto(name = "Rize", admin1 = "Rize", country = "Türkiye", latitude = 41.02, longitude = 40.52))
        assertEquals("loc-rize-41.02-40.52", city?.id)
    }

    private fun createSnapshot(
        tempC: Double = 20.0,
        feelsLikeC: Double = tempC,
        windSpeedKmh: Double = 10.0,
        humidity: Int = 55,
        rainProb48h: Int = 0,
        dust: Double = 4.0,
        aqi: Int = 25,
        currentPrecipMm: Double = 0.0,
        isDaylight: Boolean = true,
        dailyMaxUv: Double = 4.0,
        currentUv: Double = 3.0
    ): WeatherDomainSnapshot {
        val hours = (0 until 48).map { h ->
            HourlyWeatherPoint(
                isoTime = "2026-10-18T%02d:00".format(h % 24),
                temperatureC = tempC,
                feelsLikeC = feelsLikeC,
                precipitationProbability = rainProb48h,
                weatherCode = if (rainProb48h >= 50) 61 else 0
            )
        }
        val days = listOf(
            DailyWeatherPoint(
                isoDate = "2026-10-18",
                weatherCode = if (rainProb48h >= 50) 61 else 0,
                maxTempC = tempC + 3,
                minTempC = tempC - 3,
                uvIndexMax = dailyMaxUv,
                precipitationSumMm = if (rainProb48h >= 50) 4.0 else 0.0,
                maxRainProbability = rainProb48h,
                maxWindSpeedKmh = windSpeedKmh
            )
        )
        return WeatherDomainSnapshot(
            city = sampleCity,
            timezoneId = "Europe/Istanbul",
            localTimeFormatted = "14:00",
            currentTempC = tempC,
            feelsLikeC = feelsLikeC,
            humidityPercent = humidity,
            windSpeedKmh = windSpeedKmh,
            currentPrecipitationMm = currentPrecipMm,
            weatherCode = if (currentPrecipMm > 0) 61 else 0,
            isDaylight = isDaylight,
            next48Hours = hours,
            next7Days = days,
            airQuality = AirQualityDomainModel(
                europeanAqi = aqi,
                pm25 = 7.0,
                pm10 = 15.0,
                dust = dust,
                currentUvIndex = currentUv
            )
        )
    }
}
