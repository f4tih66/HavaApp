package com.kampplus.hava

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.kampplus.hava.data.local.AeroDatabase
import com.kampplus.hava.data.local.MIGRATION_1_2
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Eski sürüm (v1) kullanıcılarının favorileri güncelleme sonrası kaybolmamalı.
 * Şema JSON'ları app/schemas altından okunur.
 */
@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AeroDatabase::class.java
    )

    @Test
    fun migrate1To2KeepsFavorites() {
        helper.createDatabase(TEST_DB, 1).apply {
            execSQL(
                "INSERT INTO favorite_cities (id, name, admin1, country, latitude, longitude, lastKnownTempC, " +
                    "lastKnownFeelsLikeC, lastWeatherCode, lastRainProbPercent) " +
                    "VALUES ('loc-trabzon-41.00-39.72', 'Trabzon', 'Trabzon', 'Türkiye', 41.0, 39.72, 12.5, 11.0, 3, 40)"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 2, true, MIGRATION_1_2)
        db.query("SELECT name, lastKnownTempC, addedAtEpochMs, updatedAtEpochMs FROM favorite_cities").use { cursor ->
            assertEquals(1, cursor.count)
            cursor.moveToFirst()
            assertEquals("Trabzon", cursor.getString(0))
            assertEquals(12.5, cursor.getDouble(1), 0.0)
            assertEquals(0L, cursor.getLong(2))
            assertEquals(0L, cursor.getLong(3))
        }
        db.query("SELECT COUNT(*) FROM weather_cache").use { cursor ->
            cursor.moveToFirst()
            assertEquals(0, cursor.getInt(0))
        }
    }

    private companion object {
        const val TEST_DB = "migration-test.db"
    }
}
