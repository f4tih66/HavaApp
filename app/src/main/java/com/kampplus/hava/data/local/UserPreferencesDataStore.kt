package com.kampplus.hava.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kampplus.hava.domain.model.CityLocation
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val Context.aeroDataStore: DataStore<Preferences> by preferencesDataStore(name = "aero_user_prefs")

/**
 * Kullanıcı tercihleri: sıcaklık birimi, son seçilen şehir ve son aramalar.
 * Uygulama yeniden açıldığında kullanıcı kaldığı yerden devam eder.
 */
interface UserPreferencesStore {
    val useFahrenheitFlow: Flow<Boolean>
    val selectedCityFlow: Flow<CityLocation?>
    val recentCitiesFlow: Flow<List<CityLocation>>

    suspend fun setUseFahrenheit(useFahrenheit: Boolean)
    suspend fun setSelectedCity(city: CityLocation)
    suspend fun addRecentCity(city: CityLocation)
    suspend fun clearRecentCities()
}

@Serializable
internal data class StoredCity(
    val id: String,
    val name: String,
    val admin1: String,
    val country: String,
    val latitude: Double,
    val longitude: Double
) {
    fun toDomain() = CityLocation(id, name, admin1, country, latitude, longitude)

    companion object {
        fun from(city: CityLocation) =
            StoredCity(city.id, city.name, city.admin1, city.country, city.latitude, city.longitude)
    }
}

@Singleton
class DataStoreUserPreferencesStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json
) : UserPreferencesStore {

    private object Keys {
        val USE_FAHRENHEIT = booleanPreferencesKey("use_fahrenheit")
        val SELECTED_CITY = stringPreferencesKey("selected_city_json")
        val RECENT_CITIES = stringPreferencesKey("recent_cities_json")
    }

    private val safeData: Flow<Preferences> = context.aeroDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }

    override val useFahrenheitFlow: Flow<Boolean> = safeData
        .map { prefs -> prefs[Keys.USE_FAHRENHEIT] ?: false }
        .distinctUntilChanged()

    override val selectedCityFlow: Flow<CityLocation?> = safeData
        .map { prefs -> prefs[Keys.SELECTED_CITY]?.let(::decodeCity) }
        .distinctUntilChanged()

    override val recentCitiesFlow: Flow<List<CityLocation>> = safeData
        .map { prefs -> prefs[Keys.RECENT_CITIES]?.let(::decodeCityList).orEmpty() }
        .distinctUntilChanged()

    override suspend fun setUseFahrenheit(useFahrenheit: Boolean) {
        context.aeroDataStore.edit { it[Keys.USE_FAHRENHEIT] = useFahrenheit }
    }

    override suspend fun setSelectedCity(city: CityLocation) {
        context.aeroDataStore.edit {
            it[Keys.SELECTED_CITY] = json.encodeToString(StoredCity.serializer(), StoredCity.from(city))
        }
    }

    override suspend fun addRecentCity(city: CityLocation) {
        context.aeroDataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_CITIES]?.let(::decodeCityList).orEmpty()
            val updated = (listOf(city) + current.filterNot { it.id == city.id }).take(MAX_RECENT)
            prefs[Keys.RECENT_CITIES] = json.encodeToString(
                ListSerializer(StoredCity.serializer()),
                updated.map(StoredCity::from)
            )
        }
    }

    override suspend fun clearRecentCities() {
        context.aeroDataStore.edit { it.remove(Keys.RECENT_CITIES) }
    }

    // Bozuk/eski formatta kayıt uygulamayı çökertmez; yalnızca yok sayılır.
    private fun decodeCity(raw: String): CityLocation? =
        runCatching { json.decodeFromString(StoredCity.serializer(), raw).toDomain() }.getOrNull()

    private fun decodeCityList(raw: String): List<CityLocation> =
        runCatching {
            json.decodeFromString(ListSerializer(StoredCity.serializer()), raw).map { it.toDomain() }
        }.getOrDefault(emptyList())

    private companion object {
        const val MAX_RECENT = 5
    }
}
