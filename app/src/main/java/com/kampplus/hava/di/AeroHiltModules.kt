package com.kampplus.hava.di

import android.content.Context
import androidx.room.Room
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.kampplus.hava.BuildConfig
import com.kampplus.hava.core.config.AeroNetworkConfig
import com.kampplus.hava.core.network.MaxPayloadSizeInterceptor
import com.kampplus.hava.core.time.Clock
import com.kampplus.hava.core.time.SystemClock
import com.kampplus.hava.data.local.ALL_MIGRATIONS
import com.kampplus.hava.data.local.AeroDatabase
import com.kampplus.hava.data.local.DataStoreUserPreferencesStore
import com.kampplus.hava.data.local.FavoriteCityDao
import com.kampplus.hava.data.local.UserPreferencesStore
import com.kampplus.hava.data.local.WeatherCacheDao
import com.kampplus.hava.data.location.AndroidLocationProvider
import com.kampplus.hava.data.location.LocationProvider
import com.kampplus.hava.data.remote.api.AirQualityRetrofitApi
import com.kampplus.hava.data.remote.api.ForecastRetrofitApi
import com.kampplus.hava.data.remote.api.GeocodingRetrofitApi
import com.kampplus.hava.data.remote.datasource.AirQualityDataSource
import com.kampplus.hava.data.remote.datasource.GeocodingDataSource
import com.kampplus.hava.data.remote.datasource.RemoteAirQualityDataSource
import com.kampplus.hava.data.remote.datasource.RemoteGeocodingDataSource
import com.kampplus.hava.data.remote.datasource.RemoteWeatherDataSource
import com.kampplus.hava.data.remote.datasource.WeatherDataSource
import com.kampplus.hava.data.repository.FavoritesRepository
import com.kampplus.hava.data.repository.FavoritesRepositoryImpl
import com.kampplus.hava.data.repository.GeocodingRepository
import com.kampplus.hava.data.repository.GeocodingRepositoryImpl
import com.kampplus.hava.data.repository.WeatherRepository
import com.kampplus.hava.data.repository.WeatherRepositoryImpl
import com.kampplus.hava.domain.advisor.OutfitAdvisor
import com.kampplus.hava.domain.advisor.OutfitAdvisorEngine
import com.kampplus.hava.domain.scorer.ActivityScorer
import com.kampplus.hava.domain.scorer.CarWashActivityScorer
import com.kampplus.hava.domain.scorer.LaundryActivityScorer
import com.kampplus.hava.domain.scorer.OutdoorActivityScorer
import com.kampplus.hava.domain.scorer.RunningActivityScorer
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkAndDatabaseModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        // Katı şema ayrıştırma; isLenient kapalı, yalnızca null/bilinmeyen alanlar varsayılana döner
        ignoreUnknownKeys = true
        isLenient = false
        coerceInputValues = true
        explicitNulls = false
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(
        maxPayloadSizeInterceptor: MaxPayloadSizeInterceptor
    ): OkHttpClient {
        // Sertifika pinning bilinçli olarak kullanılmaz: Open-Meteo üçüncü taraf, anahtarsız ve hassas veri
        // taşımayan bir API'dir; CA zinciri değiştiğinde (ör. Let's Encrypt "Root YR" geçişi) pinning
        // uygulamayı tamamen kullanılamaz hale getirirdi. HTTPS zorunluluğu + sistem CA'ları yeterlidir.
        return OkHttpClient.Builder()
            .addInterceptor(maxPayloadSizeInterceptor)
            .connectTimeout(AeroNetworkConfig.CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(AeroNetworkConfig.READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(AeroNetworkConfig.WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            // Sunucunun kapattığı havuzdaki (stale) bağlantılar sessizce yeniden denensin;
            // tüm istekler idempotent GET olduğundan güvenlidir. (false iken boşta kalan
            // bağlantıyla yapılan ilk istek "bağlantı yok" hatası veriyordu.)
            .retryOnConnectionFailure(true)
            .build()
    }

    @Provides
    @Singleton
    fun provideForecastApi(okHttpClient: OkHttpClient, json: Json): ForecastRetrofitApi = Retrofit.Builder()
        .baseUrl(BuildConfig.FORECAST_BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(ForecastRetrofitApi::class.java)

    @Provides
    @Singleton
    fun provideAirQualityApi(okHttpClient: OkHttpClient, json: Json): AirQualityRetrofitApi = Retrofit.Builder()
        .baseUrl(BuildConfig.AIR_QUALITY_BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(AirQualityRetrofitApi::class.java)

    @Provides
    @Singleton
    fun provideGeocodingApi(okHttpClient: OkHttpClient, json: Json): GeocodingRetrofitApi = Retrofit.Builder()
        .baseUrl(BuildConfig.GEOCODING_BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(GeocodingRetrofitApi::class.java)

    @Provides
    @Singleton
    fun provideAeroDatabase(@ApplicationContext context: Context): AeroDatabase =
        // Destructive migration kullanılmaz: şema değişikliklerinde favoriler korunur.
        Room.databaseBuilder(context, AeroDatabase::class.java, AeroDatabase.NAME)
            .addMigrations(*ALL_MIGRATIONS)
            .build()

    @Provides
    @Singleton
    fun provideFavoriteCityDao(database: AeroDatabase): FavoriteCityDao =
        database.favoriteCityDao()

    @Provides
    @Singleton
    fun provideWeatherCacheDao(database: AeroDatabase): WeatherCacheDao =
        database.weatherCacheDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DataBindingsModule {
    @Binds @Singleton abstract fun bindWeatherDataSource(impl: RemoteWeatherDataSource): WeatherDataSource
    @Binds @Singleton abstract fun bindAirQualityDataSource(impl: RemoteAirQualityDataSource): AirQualityDataSource
    @Binds @Singleton abstract fun bindGeocodingDataSource(impl: RemoteGeocodingDataSource): GeocodingDataSource
    @Binds @Singleton abstract fun bindClock(impl: SystemClock): Clock
    @Binds @Singleton abstract fun bindLocationProvider(impl: AndroidLocationProvider): LocationProvider
    @Binds @Singleton abstract fun bindUserPreferencesStore(impl: DataStoreUserPreferencesStore): UserPreferencesStore
    @Binds @Singleton abstract fun bindWeatherRepository(impl: WeatherRepositoryImpl): WeatherRepository
    @Binds @Singleton abstract fun bindGeocodingRepository(impl: GeocodingRepositoryImpl): GeocodingRepository
    @Binds @Singleton abstract fun bindFavoritesRepository(impl: FavoritesRepositoryImpl): FavoritesRepository
    @Binds @Singleton abstract fun bindOutfitAdvisor(impl: OutfitAdvisorEngine): OutfitAdvisor
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ActivityScorerModule {
    @Binds @IntoSet abstract fun bindCarWashScorer(scorer: CarWashActivityScorer): ActivityScorer
    @Binds @IntoSet abstract fun bindLaundryScorer(scorer: LaundryActivityScorer): ActivityScorer
    @Binds @IntoSet abstract fun bindRunningScorer(scorer: RunningActivityScorer): ActivityScorer
    @Binds @IntoSet abstract fun bindOutdoorScorer(scorer: OutdoorActivityScorer): ActivityScorer
}
