package com.kampplus.hava.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "favorite_cities")
data class FavoriteCityEntity(
    @PrimaryKey val id: String,
    val name: String,
    val admin1: String,
    val country: String,
    val latitude: Double,
    val longitude: Double,
    val lastKnownTempC: Double,
    val lastKnownFeelsLikeC: Double,
    val lastWeatherCode: Int,
    val lastRainProbPercent: Int,
    @ColumnInfo(defaultValue = "0") val addedAtEpochMs: Long,
    @ColumnInfo(defaultValue = "0") val updatedAtEpochMs: Long
)

/** Çevrimdışı kullanım için şehir başına son başarılı API yanıtı (ham JSON). */
@Entity(tableName = "weather_cache")
data class WeatherCacheEntity(
    @PrimaryKey val cityId: String,
    val forecastJson: String,
    val airQualityJson: String?,
    val fetchedAtEpochMs: Long
)

@Dao
abstract class FavoriteCityDao {
    @Query("SELECT * FROM favorite_cities ORDER BY addedAtEpochMs ASC, name ASC")
    abstract fun observeAll(): Flow<List<FavoriteCityEntity>>

    @Query("SELECT * FROM favorite_cities ORDER BY addedAtEpochMs ASC, name ASC")
    abstract suspend fun getAll(): List<FavoriteCityEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_cities WHERE id = :cityId)")
    abstract fun observeExists(cityId: String): Flow<Boolean>

    @Query("SELECT * FROM favorite_cities WHERE id = :cityId")
    abstract suspend fun getById(cityId: String): FavoriteCityEntity?

    /** Aynı kimlik zaten varsa hiçbir şey yapmaz; mükerrer kayıt oluşamaz. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertIfAbsent(entity: FavoriteCityEntity): Long

    @Query("DELETE FROM favorite_cities WHERE id = :cityId")
    abstract suspend fun deleteById(cityId: String): Int

    /** Yalnızca var olan kaydı günceller; silinmiş bir favoriyi geri getirmez. */
    @Query(
        """
        UPDATE favorite_cities
        SET lastKnownTempC = :tempC, lastKnownFeelsLikeC = :feelsLikeC,
            lastWeatherCode = :weatherCode, lastRainProbPercent = :rainProb,
            updatedAtEpochMs = :updatedAt
        WHERE id = :cityId
        """
    )
    abstract suspend fun updateWeather(
        cityId: String,
        tempC: Double,
        feelsLikeC: Double,
        weatherCode: Int,
        rainProb: Int,
        updatedAt: Long
    ): Int

    /**
     * Ekle/çıkar işlemi tek bir veritabanı transaction'ı içinde yapılır;
     * hızlı çift dokunmalarda "oku-sonra-yaz" yarışı oluşmaz.
     * @return işlem sonrası favori durumu (true = eklendi)
     */
    @Transaction
    open suspend fun toggle(entity: FavoriteCityEntity): Boolean {
        return if (getById(entity.id) != null) {
            deleteById(entity.id)
            false
        } else {
            insertIfAbsent(entity)
            true
        }
    }
}

@Dao
interface WeatherCacheDao {
    @Query("SELECT * FROM weather_cache WHERE cityId = :cityId")
    suspend fun get(cityId: String): WeatherCacheEntity?

    @Upsert
    suspend fun upsert(entity: WeatherCacheEntity)

    @Query("DELETE FROM weather_cache WHERE fetchedAtEpochMs < :olderThanEpochMs")
    suspend fun deleteOlderThan(olderThanEpochMs: Long)
}

@Database(
    entities = [FavoriteCityEntity::class, WeatherCacheEntity::class],
    version = 2,
    exportSchema = true
)
abstract class AeroDatabase : RoomDatabase() {
    abstract fun favoriteCityDao(): FavoriteCityDao
    abstract fun weatherCacheDao(): WeatherCacheDao

    companion object {
        const val NAME = "aero_weather.db"
    }
}

/**
 * v1 -> v2: Favorilere eklenme/güncellenme zamanı ve çevrimdışı önbellek tablosu eklendi.
 * Mevcut favoriler korunur (destructive migration kullanılmaz).
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `favorite_cities` ADD COLUMN `addedAtEpochMs` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `favorite_cities` ADD COLUMN `updatedAtEpochMs` INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `weather_cache` (`cityId` TEXT NOT NULL, `forecastJson` TEXT NOT NULL, " +
                "`airQualityJson` TEXT, `fetchedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`cityId`))"
        )
    }
}

val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2)
