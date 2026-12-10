package com.kampplus.hava.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kampplus.hava.core.result.AeroError
import com.kampplus.hava.core.result.AeroResult
import com.kampplus.hava.data.local.AeroDatabase
import com.kampplus.hava.data.mapper.ForecastTimeWindowSlicer
import com.kampplus.hava.data.mapper.WeatherDtoToDomainMapper
import com.kampplus.hava.data.remote.datasource.AirQualityDataSource
import com.kampplus.hava.data.remote.datasource.WeatherDataSource
import com.kampplus.hava.data.remote.dto.AirQualityResponseDto
import com.kampplus.hava.data.remote.dto.CurrentAirQualityDto
import com.kampplus.hava.data.remote.dto.CurrentWeatherDto
import com.kampplus.hava.data.remote.dto.ForecastResponseDto
import com.kampplus.hava.data.repository.WeatherRepositoryImpl
import com.kampplus.hava.domain.model.WeatherDomainSnapshot
import com.kampplus.hava.testutil.FakeClock
import com.kampplus.hava.testutil.ISTANBUL
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class WeatherRepositoryTest {

    private class FakeWeatherSource : WeatherDataSource {
        var result: AeroResult<ForecastResponseDto> = AeroResult.Success(
            ForecastResponseDto(timezone = "Europe/Istanbul", current = CurrentWeatherDto(time = "2026-12-10T14:00", temperature2m = 11.0))
        )
        var calls = 0
        override suspend fun fetchForecast(latitude: Double, longitude: Double): AeroResult<ForecastResponseDto> {
            calls++
            return result
        }
    }

    private class FakeAirSource : AirQualityDataSource {
        var result: AeroResult<AirQualityResponseDto> =
            AeroResult.Success(AirQualityResponseDto(CurrentAirQualityDto(europeanAqi = 42)))
        override suspend fun fetchAirQuality(latitude: Double, longitude: Double) = result
    }

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val clock = FakeClock()
    private val weatherSource = FakeWeatherSource()
    private val airSource = FakeAirSource()
    private lateinit var db: AeroDatabase
    private lateinit var repository: WeatherRepositoryImpl

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AeroDatabase::class.java).allowMainThreadQueries().build()
        repository = WeatherRepositoryImpl(
            weatherSource, airSource, WeatherDtoToDomainMapper(ForecastTimeWindowSlicer()),
            db.weatherCacheDao(), Json { ignoreUnknownKeys = true; explicitNulls = false }, clock
        )
    }

    @After
    fun tearDown() = db.close()

    private fun AeroResult<WeatherDomainSnapshot>.data() = (this as AeroResult.Success).data

    @Test
    fun memoryCacheAvoidsRepeatedRequestsWithinTtl() = runTest {
        repository.getWeatherSnapshot(ISTANBUL)
        repository.getWeatherSnapshot(ISTANBUL)
        assertEquals(1, weatherSource.calls)

        repository.getWeatherSnapshot(ISTANBUL, forceRefresh = true)
        assertEquals(2, weatherSource.calls)

        clock.now += 6 * 60 * 1000L
        repository.getWeatherSnapshot(ISTANBUL)
        assertEquals(3, weatherSource.calls)
    }

    @Test
    fun airQualityFailureDoesNotBreakWeather() = runTest {
        airSource.result = AeroResult.Failure(AeroError.Timeout)
        val snapshot = repository.getWeatherSnapshot(ISTANBUL).data()
        assertEquals(11.0, snapshot.currentTempC, 0.0)
    }

    @Test
    fun offlineFallsBackToLastSavedDataAndMarksIt() = runTest {
        val online = repository.getWeatherSnapshot(ISTANBUL).data()
        assertFalse(online.isOfflineData)

        weatherSource.result = AeroResult.Failure(AeroError.NetworkOffline)
        clock.now += 60 * 60 * 1000L
        val offline = repository.getWeatherSnapshot(ISTANBUL, forceRefresh = true).data()
        assertTrue(offline.isOfflineData)
        assertEquals(11.0, offline.currentTempC, 0.0)
        assertEquals(42, offline.airQuality.europeanAqi)
        assertEquals(online.fetchedAtEpochMs, offline.fetchedAtEpochMs)
    }

    @Test
    fun offlineDataOlderThan24HoursIsNotShown() = runTest {
        repository.getWeatherSnapshot(ISTANBUL)
        weatherSource.result = AeroResult.Failure(AeroError.NetworkOffline)
        clock.now += 25 * 60 * 60 * 1000L
        val result = repository.getWeatherSnapshot(ISTANBUL, forceRefresh = true)
        assertEquals(AeroResult.Failure(AeroError.NetworkOffline), result)
    }

    @Test
    fun nonRetryableErrorsDoNotUseOfflineCache() = runTest {
        repository.getWeatherSnapshot(ISTANBUL)
        weatherSource.result = AeroResult.Failure(AeroError.ClientError(400))
        val result = repository.getWeatherSnapshot(ISTANBUL, forceRefresh = true)
        assertTrue(result is AeroResult.Failure)
    }
}
